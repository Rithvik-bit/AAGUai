#!/usr/bin/env python3
"""Build schema-compatible SMS splits from bundled seed or original public corpora.
Run from any directory. Full mode downloads only known dataset URLs; never visits URLs inside SMS.
"""
import argparse,csv,hashlib,html,io,json,random,re,urllib.request
from collections import Counter,defaultdict
from pathlib import Path
from datetime import date
import numpy as np
from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.neighbors import NearestNeighbors
from sklearn.model_selection import GroupShuffleSplit
ROOT=Path(__file__).resolve().parents[1]
COLS='id text label category language source campaign_id synthetic collected_on'.split()
SOURCES={
'mishra_soni':('https://raw.githubusercontent.com/nmbenton/INFO-4360-Project/main/data/Dataset_5971.csv','30aa7accdb18d8d932f296c70f95090d46eb7c39'),
'imc25':('https://raw.githubusercontent.com/reportsmishing/Smishing-Dataset-IMC25/main/dataset/final_dataset_output.csv','c16a7d40c19624ffa8c63ad4872fbb0c62d6faa6'),
'india_sms':('https://raw.githubusercontent.com/junioralive/india-spam-sms-classification/main/dataset/spam_ham_india.csv','2f8552223ceafc22ce634a659a5f947ad44e4d88')}
DATE='2026-12-11'
def clean(t):
 t=html.unescape(t)
 t=re.sub(r'\b[\w.+-]+@[\w.-]+\b','<EMAIL>',t)
 t=re.sub(r'(?:https?://|www\.)\S+|\b[\w-]+(?:\.[\w-]+)*\.(?:com|net|org|in|io|co|ly|me|info|xyz|uk|site|link|online)(?:/\S*)?','<URL>',t,flags=re.I)
 t=re.sub(r'(?:\+?\d[\s().-]*){7,}\d','<PHONE>',t)
 t=re.sub(r'\b\d{4,8}\b','<NUM>',t)
 return re.sub(r'\s+',' ',t).strip()
def category(t,src_label):
 direct={'banking':'bank_kyc','delivery':'delivery','hey mum/dad':'personal','government':'other','telecom':'other'}
 if src_label in direct:return direct[src_label]
 for cat,pat in [('bank_kyc',r'\b(kyc|atm|bank|card|account|verify)\b'),('lottery_prize',r'\b(prize|won|winner|award|gift|claim|contest)\b'),('delivery',r'\b(parcel|delivery|courier|shipping)\b'),('job_offer',r'\b(job|recruitment|hiring|vacancy)\b'),('investment',r'\b(investment|bitcoin|crypto|stocks)\b'),('loan',r'\b(loan|loans)\b'),('utility_bill',r'\b(electricity|utility)\b'),('otp',r'\b(otp|passcode)\b'),('transaction_alert',r'\b(transaction|debited|credited|recharge)\b')]:
  if re.search(pat,t,re.I):return cat
 return 'other'
def language(t):
 if re.search('[\u0c00-\u0c7f]',t):return 'mixed' if re.search('[a-zA-Z]{2,}',re.sub(r'<[^>]+>','',t)) else 'te'
 if re.search('[\u0900-\u097f]',t):return 'mixed' if re.search('[a-zA-Z]{2,}',re.sub(r'<[^>]+>','',t)) else 'hi'
 return 'en'  # only a provisional heuristic; Romanised languages need manual review

def row(src,n,l,t,full):
 t=clean(t); l=l.strip().lower(); label='unsure'
 if src=='mishra_soni':label={'ham':'legit','smishing':'scam'}.get(l,'unsure')
 elif src=='india_sms':label='legit' if l=='ham' else 'unsure'
 elif src=='imc25':label='scam' if l in {'banking','delivery','government','telecom','hey mum/dad'} or (not full and l=='others') else 'unsure'
 if not t:return None
 rid=f'{src}-{n}';return dict(id=rid,text=t,label=label,category=category(t,l),language=language(t),source='dataset:'+src,campaign_id='',synthetic='false',collected_on=str(date.today()) if full else DATE,source_label=l,source_record=n,source_url=SOURCES[src][0],source_blob=SOURCES[src][1],verification='source_label_only',review='required' if full else 'seed_redacted_source_label_only')
def seed():
 for src,file in [('mishra_soni','mishra_seed.tsv'),('imc25','imc_seed.tsv'),('india_sms','india_seed.tsv')]:
  for n,l,t in csv.reader((ROOT/'provenance'/file).open(encoding='utf-8'),delimiter='\t',quoting=csv.QUOTE_NONE):yield row(src,int(n),l,t,False)
def full():
 for src,(url,expected) in SOURCES.items():
  print('Downloading',src,flush=True)
  with urllib.request.urlopen(url,timeout=120) as resp:b=resp.read()
  blob=hashlib.sha1(b'blob '+str(len(b)).encode()+b'\0'+b).hexdigest()
  if blob!=expected:raise RuntimeError(f'{src} upstream blob changed: {blob}; review provenance before accepting')
  for n,r in enumerate(csv.DictReader(io.StringIO(b.decode('utf-8-sig',errors='replace'))),2):
   if src=='mishra_soni':l,t=r.get('LABEL'),r.get('TEXT')
   elif src=='india_sms':l,t=r.get('Label'),r.get('Msg')
   else:
    if r.get('language','').strip().lower() not in {'english','telugu','hindi'}:continue
    l,t=r.get('scam_type'),r.get('text')
   if l and t:yield row(src,n,l,t,True)
def norm(t):return re.sub(r'[^\w]+',' ',re.sub(r'\d+','0',t.lower())).strip()
def save(path,rows,columns):
 with path.open('w',newline='',encoding='utf-8') as f:
  w=csv.DictWriter(f,fieldnames=columns,extrasaction='ignore');w.writeheader();w.writerows(rows)
def main():
 p=argparse.ArgumentParser();p.add_argument('--full',action='store_true');p.add_argument('--out',type=Path);a=p.parse_args();out=a.out or ROOT/('full_data_review_required' if a.full else 'data');out.mkdir(parents=True,exist_ok=True)
 raw=[r for r in (full() if a.full else seed()) if r]; by=defaultdict(list)
 for r in raw:by[norm(r['text'])].append(r)
 rows=[]; dropped=0
 for key,rs in by.items():
  if not key or len({r['label'] for r in rs if r['label']!='unsure'})>1:dropped+=len(rs);continue
  # retain external holdout if duplicated across sources
  rs.sort(key=lambda r:(r['label']=='unsure',r['source']=='dataset:mishra_soni'))
  rows.append(rs[0]);dropped+=len(rs)-1
 # template similarity groups across every source. This is not authoritative campaign identity.
 X=TfidfVectorizer(analyzer='char',ngram_range=(3,5),min_df=1).fit_transform([norm(r['text']) for r in rows]);parent=list(range(len(rows)))
 def find(i):
  while parent[i]!=i:parent[i]=parent[parent[i]];i=parent[i]
  return i
 def union(i,j):
  a,b=find(i),find(j)
  if a!=b:parent[max(a,b)]=min(a,b)
 nn=NearestNeighbors(metric='cosine',algorithm='brute',n_jobs=1).fit(X)
 for start in range(0,len(rows),128):
  ds,ix=nn.radius_neighbors(X[start:start+128],radius=.25,return_distance=True)
  for j,inds in enumerate(ix):
   for k in inds:union(start+j,int(k))
 # Explicit known close-template pairs in starter seed.
 if not a.full:
  ids={r['id']:i for i,r in enumerate(rows)}
  for x,y in [(171,1244),(56,384),(666,1351),(535,572)]:
   if f'mishra_soni-{x}' in ids and f'mishra_soni-{y}' in ids:union(ids[f'mishra_soni-{x}'],ids[f'mishra_soni-{y}'])
 for i,r in enumerate(rows):r['campaign_id']='approx-'+hashlib.sha256(rows[find(i)]['id'].encode()).hexdigest()[:14]
 ext_groups={r['campaign_id'] for r in rows if r['source']!='dataset:mishra_soni' and r['label']!='unsure'}
 external=[r for r in rows if r['source']!='dataset:mishra_soni' and r['label']!='unsure']; quarantine=[r for r in rows if r['label']=='unsure' or (r['source']=='dataset:mishra_soni' and r['campaign_id'] in ext_groups)]
 pool=[r for r in rows if r['source']=='dataset:mishra_soni' and r['label']!='unsure' and r['campaign_id'] not in ext_groups]
 # choose reproducible split with both classes and approximate proportions; groups cannot cross.
 best=None
 for seed_i in range(42,142):
  idx=np.arange(len(pool));g=[r['campaign_id'] for r in pool];tr,rest=next(GroupShuffleSplit(n_splits=1,test_size=.30,random_state=seed_i).split(idx,groups=g));va,te=next(GroupShuffleSplit(n_splits=1,test_size=.5,random_state=seed_i).split(rest,groups=[g[i] for i in rest]));parts=[[pool[i] for i in tr],[pool[rest[i]] for i in va],[pool[rest[i]] for i in te]]
  if any(len({r['label'] for r in q})<2 for q in parts):continue
  score=sum(abs(len(q)/len(pool)-f)+abs(sum(r['label']=='scam' for r in q)/len(q)-sum(r['label']=='scam' for r in pool)/len(pool)) for q,f in zip(parts,[.7,.15,.15]))
  if best is None or score<best[0]:best=(score,parts)
 if best is None:raise RuntimeError('No valid grouped split')
 parts=dict(zip(['train','validation','test'],best[1]));parts['external_test']=external;parts['review_queue']=quarantine
 meta=[];stats={}
 for name,rs in parts.items():
  save(out/(name+'.csv'),rs,COLS);stats[name]={'rows':len(rs),'labels':dict(Counter(r['label'] for r in rs)),'sources':dict(Counter(r['source'] for r in rs))};meta.extend(dict(r,split=name) for r in rs)
 save(out/'metadata.csv',meta,['id','split','source_label','source_record','source_url','source_blob','verification','review'])
 core=[parts[k] for k in ('train','validation','test','external_test')]
 for i,x in enumerate(core):
  for y in core[i+1:]:
   assert not ({r['campaign_id'] for r in x}&{r['campaign_id'] for r in y});assert not ({norm(r['text']) for r in x}&{norm(r['text']) for r in y})
 report={'mode':'full_review_required' if a.full else 'seed','input_rows':len(raw),'dedup_or_conflict_dropped':dropped,'splits':stats,'cross_split_normalized_exact_overlap':0,'cross_split_approximate_group_overlap':0,'grouping':'char 3-5 TF-IDF cosine >= .75 plus selected seed pairs; estimated, not verified campaign IDs','limitations':'Source labels, inferred categories/languages, unknown campaign identities, review needed. Full mode PII regex is not sufficient for public release.'}
 (out/'report.json').write_text(json.dumps(report,indent=2));print(json.dumps(report,indent=2))
if __name__=='__main__':main()
