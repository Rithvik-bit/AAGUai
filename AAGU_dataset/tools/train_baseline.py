#!/usr/bin/env python3
"""Smoke-test only: evaluate a word/character TF-IDF logistic regression baseline."""
import argparse,csv,json
from pathlib import Path
from sklearn.pipeline import Pipeline,FeatureUnion
from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import classification_report,confusion_matrix
ROOT=Path(__file__).resolve().parents[1]
def read(path):
 with path.open(encoding='utf-8',newline='') as f:return [r for r in csv.DictReader(f) if r['label'] in {'scam','legit'}]
def main():
 p=argparse.ArgumentParser();p.add_argument('--data-dir',type=Path,default=ROOT/'data');a=p.parse_args()
 train=read(a.data_dir/'train.csv');model=Pipeline([('features',FeatureUnion([('word',TfidfVectorizer(ngram_range=(1,2),sublinear_tf=True)),('char',TfidfVectorizer(analyzer='char',ngram_range=(3,5),sublinear_tf=True))])),('clf',LogisticRegression(class_weight='balanced',max_iter=1000,random_state=42))]);model.fit([r['text'] for r in train],[r['label'] for r in train]);out={}
 for split in ['validation','test','external_test']:
  rows=read(a.data_dir/(split+'.csv'))
  if not rows:continue
  pred=model.predict([r['text'] for r in rows]);actual=[r['label'] for r in rows];out[split]={'n':len(rows),'confusion_matrix_labels':['legit','scam'],'confusion_matrix':confusion_matrix(actual,pred,labels=['legit','scam']).tolist(),'classification_report':classification_report(actual,pred,labels=['legit','scam'],zero_division=0,output_dict=True)}
 print(json.dumps(out,indent=2))
if __name__=='__main__':main()
