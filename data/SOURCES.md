# Data sources for Aagu AI (scam vs legitimate SMS)

Researched 2026-12-11. Each dataset page was opened (Hugging Face cards were read through the Hub API, other pages
were fetched). **"Not verified"** means the page did not load, sat behind a login, or did not say. A licence on a
Hugging Face card is **the uploader's claim**. It does not clear data the uploader took from elsewhere.

**Sum-up:** no verified public corpus of **real** Indian scam SMS exists, and none of **real** Indian legitimate
bank, OTP or delivery SMS. For Telugu, the only real collection (IEEE DataPort, Dravidian) needs a subscription and
is mostly promotional spam, not fraud. Every India-focused set on Hugging Face is wholly or partly LLM-generated or
template-generated. The test set must therefore come from consented collection (section 5).

---

## 1–2. Public datasets

### A. Real messages (non-Indian or general spam)

| Dataset | Size | Languages | Real / synthetic | Labels | Licence | Commercial use |
|---|---|---|---|---|---|---|
| [UCI SMS Spam Collection](https://archive.ics.uci.edu/dataset/228/sms+spam+collection) (DOI 10.24432/C5CC84) | 5,574. Per-source counts sum to 747 spam / 4,827 ham (my arithmetic) | English (UK and Singapore sources; page does not list languages) | Real. Grumbletext, NUS SMS Corpus volunteers, other free research sources | By source; each line has a class | **CC BY 4.0** on the UCI page. The [HF mirror](https://huggingface.co/datasets/ucirvine/sms_spam) says `license:unknown`; treat UCI as the authority | Yes, with attribution |
| [Mendeley: SMS Phishing Dataset (Mishra & Soni)](https://data.mendeley.com/datasets/f45bkkt8pr/1) (DOI 10.17632/f45bkkt8pr.1) | 5,971: 4,844 ham, 489 spam, 638 smishing | Not stated (English) | "converting the images obtained from the Internet to text". Overlaps heavily with UCI: a systematic review is reported to say 4,753 shared rows (from a search summary; review not opened) | "based on the source of extraction" | **CC BY 4.0** | Licence allows it. Mendeley's site footer reserves TDM/AI-training rights for site content; that footer is not the dataset licence. Not verified which wins |
| [Smishtank dataset (arXiv 2402.18430)](https://arxiv.org/abs/2402.18430) | Smishing only. 1,090 (abstract) vs 1,062 (HTML v2): **conflict** | Not stated (likely US-centric, not verified) | Real user submissions to smishtank.com | Manual analysis plus VirusTotal, tactics, domain checks | **Dataset licence not verified.** The CC BY-NC-SA 4.0 badge covers the paper. Download page `smishtank.com/dataset` not opened | Not verified |
| [FredZhang7/all-scam-spam](https://huggingface.co/datasets/FredZhang7/all-scam-spam) | 42,619 | 43 languages listed; no Telugu | Mostly existing corpora (UCI, Enron, SpamAssassin) plus 1,040 rows the author collected "with some help from ChatGPT" | Inherited plus the author's own | Card says Apache-2.0; upstream (Enron, SpamAssassin) licences not verified | Not verified. Mostly email, low value for SMS |

### B. Indian-focused (all synthetic or of unclear provenance)

| Dataset | Size | Languages | Real / synthetic | Labels | Licence | Commercial use |
|---|---|---|---|---|---|---|
| [Ridham115/indian-scam-sms-synthetic-audited](https://huggingface.co/datasets/Ridham115/indian-scam-sms-synthetic-audited) | 1,580: 797 scam, 783 safe | Hinglish 639, en 262, hi 167, bn_en 135, mr_en 127, **te_en (Romanised Telugu) 125**, ta_en 125 | **100% LLM-written** (Gemini, gpt-oss-120b) | Generator's requested label, then an automatic audit. Claude reviewed 304 rows; 1,350 rows unread. No native-speaker check | CC BY 4.0, plus the model providers' output terms (the card says so) | Licence allows it, but Gemini terms restrict some uses. The `generator` column lets you filter. Card warns of a shortcut: scam rows use invented domains, safe rows use real ones. Re-upload: [bhavya2910/…](https://huggingface.co/datasets/bhavya2910/indian-scam-sms-synthetic-audited) (same card, same rows) |
| [ArnabSaha1996/indiascam-9](https://huggingface.co/datasets/ArnabSaha1996/indiascam-9) | Train 1,829 (1,469 fraud / 360 legit, 9 classes). Test "IndiaScam-Bench-2026" 467 | en, hi, Hinglish, "romanized regional (Tenglish / Manglish / Marathi-English)"; per-language counts not stated | Train: **Claude-generated**. Test: card calls it "real/permissively-licensed public Indian SMS (CloveAI, Ridham115) relabeled" plus hand-written rows. **Ridham115 is fully synthetic and CloveAI looks templated (below), so this is not real-traffic test data** | Generated per class. Test auto-labelled with spot audits | CC BY 4.0 + LLM output terms | Same caveat. URLs and phones replaced with placeholders, so URL features learned from it won't carry over |
| [anmolshrivastav/scam_ham_india_14_languages](https://huggingface.co/datasets/anmolshrivastav/scam_ham_india_14_languages) | 14,000 (train 12,600 / test 1,400), exactly 7,000/7,000 | 14 incl. **Telugu (te) ~1,000**, Hinglish ~1,000, en, hi | Tagged `synthetic`. Card does not say how it was made. Exactly 1,000 rows per language and a 50:50 split suggest generation (my inference) | Not stated | Card says MIT | Not verified. **Telugu rows not inspected for naturalness or script** |
| [anmolshrivastav/scam-ham-india](https://huggingface.co/datasets/anmolshrivastav/scam-ham-india) | 2,272: 1,377 ham, 895 spam | English only (card) | "real-world Indian SMS/message samples and augmented synthetic examples". **Share not stated.** Sources `data1.csv` and `data2.csv` not named | Not stated | Card says Apache-2.0; upstream not verified | Not verified. Card identical to [carnageiron/scam-ham-india](https://huggingface.co/datasets/carnageiron/scam-ham-india). `sujithhhhhhhh/scam-ham-india` has the same name, not opened |
| [CloveAI/india-spam-sms](https://huggingface.co/datasets/CloveAI/india-spam-sms) | 20,010 (`text`, `label` 0/1) | English | **Provenance not stated.** The 15-row preview shows template fills such as a balance of "INR Natarajan", a bill amount of "INR Khare LLC" and "Earn ₹7938185397 daily". Likely generated (not verified) | Not stated | Card says MIT; no provenance | Not recommended: the label likely follows the template |
| [bolewara/hinglish-scam-text-dataset](https://huggingface.co/datasets/bolewara/hinglish-scam-text-dataset) | 3,787; Hinglish is only 35 scam + 28 benign | en, Hinglish | English from UCI plus "curated". Hinglish hand-written by the author | Author | CC BY 4.0 | Allowed. Tiny Hinglish part; English duplicates UCI |
| [dbarbedillo/SMS_Spam_Multilingual_Collection_Dataset](https://huggingface.co/datasets/dbarbedillo/SMS_Spam_Multilingual_Collection_Dataset) | 5,574 × 21 columns | UCI machine-translated (hi, bn, mr, …; **no Telugu**) | Machine translation of UCI | UCI's | Card says GPL | Unclear for model weights. Low value |
| [alusci/sms-otp-spam-dataset](https://huggingface.co/datasets/alusci/sms-otp-spam-dataset) | 10,000 (90% valid / 10% not) | English | Synthetic | Generator | MIT | Allowed. Not Indian; OTP format only |
| [haxrits/adaption-sms-fraud-classification](https://huggingface.co/datasets/haxrits/adaption-sms-fraud-classification) | 8,066 | English 94%, German 2%, Dutch 2% | "remastered" with an AI data platform; origin not stated | Not stated | **No licence** (no rights granted) | **Exclude.** Not Indian despite the "ScamShield-IN" demo link |

### C. Real Indian-language collections (gated)

| Dataset | Size | Languages | Real / synthetic | Labels | Licence | Commercial use |
|---|---|---|---|---|---|---|
| [Spam SMS in Dravidian Languages](https://ieee-dataport.org/documents/spam-sms-dravidian-languages) (DOI 10.21227/dcym-pd69) | "Nearly 7700"; class split not stated | English, Tamil, **Telugu**, Kannada, Malayalam, plus Romanised Tamil. **Telugu share not verified** | Real: collected through a Google form sent to friends and contacts | "Language experts" | Creative Commons Attribution (link to CC BY 4.0) | Licence allows it, but the file needs an **IEEE DataPort subscription**; contents not seen. Search summary says spam is mostly promotional, not fraud (not verified) |
| [Spam SMS in Hindi Language](https://ieee-dataport.org/documents/spam-sms-hindi-language) (DOI 10.21227/5y8x-n678) | 3,894 | Mostly Hindi | Real: "from their experiences and those shared by friends and peers" | Not stated | CC BY (link to 4.0) | Same gate; not seen |

### D. Not verified (gated, or known only from search summaries)
- [gandharvbakshi/SMS-dataset-OTP-OTP_INTENT_Phishing](https://huggingface.co/datasets/gandharvbakshi/SMS-dataset-OTP-OTP_INTENT_Phishing): manual gate, card not readable.
- [M-Arjun/SpamShield-Datasets](https://huggingface.co/datasets/M-Arjun/SpamShield-Datasets): auto gate. You can accept its terms and read it. A [dev.to post](https://dev.to/arjun-m/i-built-a-multilingual-spam-detection-dataset-with-149k-messages-across-23-languages-52ac) claims 149K messages in 23 languages incl. Hinglish (not verified).
- [Mendeley vmg875v4xs](https://data.mendeley.com/datasets/vmg875v4xs/1): 10,191 messages, 3,397 per class, LLM-generated from Mishra & Soni, CC BY 4.0. Page **opened**, but it is derived from f45 and therefore from UCI: it leaks.
- HinSpam (model, not data), Seerie, arXiv 2508.05276: only from search summaries.

### Overlap warning
UCI text is inside Mishra & Soni, vmg875v4xs (built from it), dbarbedillo, bolewara and FredZhang7. IndiaScam-Bench
reuses Ridham115 and CloveAI. **Deduplicate across all sources (exact and near-duplicate) before the
`campaign_id` split**, or the test set leaks.

### E. Social media (Reddit, X, forums), checked 2026-12-11

| Source | What was confirmed | Licence / terms | Use for Aagu |
|---|---|---|---|
| [mobile-scam-analysis/mms-characterization](https://github.com/mobile-scam-analysis/mms-characterization) (paper [arXiv 2605.16656](https://arxiv.org/abs/2605.16656)) | Repo licence **CC-BY-4.0** (GitHub API plus LICENSE file read). `scam_data/` has 7 zipped CSVs (about 83 MB zipped). Paper says 175,430 Reddit-reported scams, June 2020–Dec 2025, no usernames (from a search summary). **Part 7 checked:** 24,105 rows, no header; column 1 is OCR text of screenshots (noisy), plus a date and a count. **India-related rows: 86 of 24,105 (0.4%); Telugu script: 0.** Scam-only: no legit messages | CC BY 4.0 on the repo. Text originates from Reddit posts, and Reddit's own terms were **not verified** (page blocked here) | **In use** (`ml/build_corpus.py`, `load_reddit`): all 7 parts downloaded (about 211k CSV rows, more than the paper's 175,430; the difference was not investigated), OCR debris filtered, deduplicated, random 30k kept as `scam`. Caveats: screenshots often include the victim's own replies, and text stays noisy |
| [reportsmishing/Smish](https://github.com/reportsmishing/Smish) ("Fishing for Smishing", IMC 2025, [paper](https://discovery.ucl.ac.uk/10214522/1/Agarwal_IMC_2025_Smishing.pdf)) | Search summary: pseudo-anonymised smishing reports from 5 public forums. GitHub API timed out: **contents and licence not verified** | Not verified | Check by hand |
| [reportsmishing/Smishing-Dataset-IMC25](https://github.com/reportsmishing/Smishing-Dataset-IMC25) (same paper, the released artifact) | Downloaded 2026-12-11 via the AAGU dataset pack; blob `c16a7d40…` matches. 33,869 reports, 22,078 English, 175 Hindi, **2 Telugu**. Already masked by the authors (`<PHONE_NUMBER>`, `<DATE_TIME>`, `<NAMED_ENTITY>`). | CC BY 4.0 (per pack provenance) | Used as external scam stress test only; see `AAGU_dataset/INTEGRATION.md` |
| SpamHunter ([arXiv 2204.01233](https://arxiv.org/abs/2204.01233)) | Search summary: 21,918 SMS spam messages from X screenshots, 75 countries. **Release and licence not verified** (page blocked) | Not verified | Check by hand |
| Smishtank (`smishtank.com/dataset`) | Page blocked here | Not verified | Check by hand |
| r/IsThisAScamIndia | Found through Reddit mirrors only. Posts cover HDFC phishing, call forwarding, fake jobs and investment, "is this RBI SMS real?" questions. reddit.com page blocked here | Reddit terms not verified | Main India community. Collect only through the official API under Reddit's terms, or ask moderators to share a consented call-out |

**Platform terms not verified.** These pages were blocked here: Reddit Data API Terms and Public Content Policy, X
Developer Agreement, Telegram ToS. Several of them are reported to restrict crawling and ML training (the Smishtank
paper says X now "strictly forbid[s] data crawling"). **Read them before any scraping.** Prefer released research
datasets with a licence, or consented donation.

**Personal data.** Screenshots on Reddit and X carry victims' and third parties' numbers, names and account
digits. Scrub them with `clean.py` before storage, even when the dataset is CC BY.

---

## 3. Official sources of scam examples

| Source | What was confirmed | Reuse terms |
|---|---|---|
| [RBI BE(A)WARE booklet](https://rbi.org.in/commonperson/English/Scripts/BeAware.aspx) ([PDF](https://rbi.org.in/commonperson/Upload/english/Content/PDFs/English%20BEAWARE.pdf), 39 pp.) | PDF downloaded; **text not extracted, contents not verified** | "© Reserve Bank of India. All Rights Reserved." |
| [RBI Sachet](https://sachet.rbi.org.in/) | Page came back empty: **not verified** | – |
| [CERT-In](https://www.cert-in.org.in/s2cMainServlet?pageid=PUBWEL01) | Front-page advisories list malware and vulnerabilities; **no SMS or smishing advisories seen** | Terms page not opened |
| [cybercrime.gov.in](https://cybercrime.gov.in/) | Connection refused from here: **not verified** (try it from India) | – |
| [Sanchar Saathi – Chakshu](https://sancharsaathi.gov.in/sfc/) (DoT) | Scam-type list (bank/wallet/SIM/gas/electricity/KYC update, government-official impersonation, sextortion). No message texts | None stated |
| [I4C awareness](https://i4c.mha.gov.in/awareness.aspx) | Links to "[Spot the Scam](https://i4c.mha.gov.in/cyber-awareness-material/book/Spot%20the%20Scam%20Brochure.pdf)" and "[DOs & Don'ts](https://i4c.mha.gov.in/cyber-awareness-material/book/DOs%20Donts%20English.pdf)"; **PDF contents not read** | "free for Non-Commercial Use (for Awareness Purpose only)" |
| NPCI, SBI, HDFC security pages | NPCI page returned no text. SBI security-tips URL redirected to `sbi.bank.in` and then 404. HDFC (`hdfc.bank.in/security`) had no SMS formats | – |

**Licence trap:** `data/DATASET_CARD.md` allows `source=advisory`. RBI is "All Rights Reserved" and I4C is
non-commercial only. **Copying their example texts into a commercial training set is not cleared.** Use them for
scam *categories* and rubric design, and ask the publisher before copying any text.

---

## 4. Legitimate bank, OTP and delivery formats

No public, verified corpus of **real** Indian legitimate transactional SMS was found. What exists:

- **Sender-header suffix (-P promotional, -S service, -T transactional, -G government)**, added by the operator,
  reportedly from 6 May 2025. **Confirmed only through news and a vendor forum**
  ([Zee Business](https://www.zeebiz.com/economy-infra/telecom/news-trai-sms-rules-2025-what-do-s-p-g-t-in-message-headers-really-mean-sms-trai-regulations-telecom-rules-avoid-sms-scams-369409),
  [India TV](https://www.indiatvnews.com/technology/news/understanding-sms-suffixes-what-s-g-p-and-t-mean-and-how-they-help-you-avoid-scams-2025-08-29-1005732),
  [Zoho](https://help.zoho.com/portal/en/community/topic/important-update-trai-mandates-new-sms-header-format)), not
  TRAI's own text. [TRAI UCC page](https://www.trai.gov.in/ucc) and [header portal](https://smsheader.trai.gov.in/) link
  header registration. If confirmed, it is a strong, nearly free feature: the share flow often loses the header, so
  ask the user for it or read it when available.
- **`.bank.in` domains.** RBI circular RBI/2025-26/28 (22 Apr 2025) told banks to migrate by 31 Oct 2025
  ([RBI circular](https://website.rbi.org.in/web/rbi/-/notifications/circular-migration-to-.bank.in-domain),
  [Business Standard](https://www.business-standard.com/finance/news/rbi-asks-banks-to-complete-migration-to-bank-in-domain-by-october-31-2025-125042201515_1.html)).
  Observed here: `sbi.co.in` → `sbi.bank.in` and `hdfcbank.com` → `hdfc.bank.in`. Status after the deadline not
  verified. Useful for the URL baseline. NBFCs reportedly get `fin.in` ([law.asia](https://law.asia/rbi-domain-migration-mandate/), not verified).
- **Hard negatives in the synthetic sets** (Ridham115 `safe` rows, IndiaScam-9 `legit_*`, 14-language ham). Use them
  for **training only**.
- **Real formats must come from consented donors** (section 5). Bank, UPI, OTP, courier and bill messages from
  donors' own inboxes are the only real legitimate source. They matter most for the <1% false-alarm target.

---

## 5. Gaps and the consented-collection plan

**Gaps**
1. **Real Telugu or Romanised-Telugu scams: none public.** Telugu is synthetic (Ridham115 te_en 125; 14-language
   te ~1,000, not inspected; IndiaScam-9 "Tenglish", count not stated) or gated and promotional (Dravidian).
2. **Real Indian legitimate transactional SMS: none public.**
3. **Real Hinglish scams:** only 35 hand-written rows (bolewara).
4. Newer scam types (digital arrest, task/investment scams, APK lures) exist only as synthetic rows.
5. `ml/README.md` keeps synthetic rows out of test, so **the test set for Telugu and for legitimate messages can only
   come from collection.**

**Plan**
- **Consent.** Notice in Telugu and English: what is collected, why (training an on-device detector), who sees it,
  how long it is kept, how to withdraw or delete it (give each donor a donation ID). Make it a tick-box, not on by
  default. Under India's DPDP Act, consent must be specific and withdrawable. Ask a lawyer to check the wording
  (not legal advice).
- **Third parties.** A forwarded message holds other people's names, numbers and account digits. Scrub on the device
  before upload (port `data/clean.py` rules), let the donor see the scrubbed text before sending, then do a manual
  name pass.
- **Ask for legitimate messages as hard as scams.** Bank debits and credits, UPI, OTPs, courier, electricity bills,
  in both scripts and Romanised Telugu. Record the sender header (with -S/-T suffix) where the donor can copy it.
- **Recruit** through the existing share-to-check flow (opt-in "donate this message"), family and community groups in
  AP and Telangana, and college volunteers. Pay or thank donors without paying per scam, which invites fakes.
- **Labelling.** Two native Telugu speakers label each row independently using `data/LABELLING_GUIDE.md`. Report
  Cohen's kappa and send disagreements to a third.
- **Fill `campaign_id`** (group the same template and URL) and `collected_on`. Hold out whole recent campaigns for test.
- **Target** (from the card): ≥500 Telugu or Romanised-Telugu rows, about half legitimate.

---

## Sources
- https://archive.ics.uci.edu/dataset/228/sms+spam+collection
- https://huggingface.co/datasets/ucirvine/sms_spam
- https://data.mendeley.com/datasets/f45bkkt8pr/1
- https://data.mendeley.com/datasets/vmg875v4xs/1
- https://arxiv.org/abs/2402.18430 · https://arxiv.org/html/2402.18430v2
- https://ieee-dataport.org/documents/spam-sms-dravidian-languages
- https://ieee-dataport.org/documents/spam-sms-hindi-language
- Hugging Face cards linked in the tables above
- https://rbi.org.in/commonperson/English/Scripts/BeAware.aspx
- https://www.cert-in.org.in/s2cMainServlet?pageid=PUBWEL01
- https://sancharsaathi.gov.in/sfc/
- https://i4c.mha.gov.in/awareness.aspx
- https://www.trai.gov.in/ucc
- https://website.rbi.org.in/web/rbi/-/notifications/circular-migration-to-.bank.in-domain
- News and forum links for the header suffix in section 4
