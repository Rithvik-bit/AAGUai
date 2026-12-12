# Collection playbook: real Telugu and Indian-English messages

Public data cannot fill the gaps (see `SOURCES.md`): no real legit Indian transactional SMS and no real
Telugu scams. Every route below gets **real** messages **with consent**. Order = fastest first.

## 1. Inbox exports from donors (legit + scams that reached them)

The fastest source of real legit bank, UPI, OTP, courier and bill SMS, and of the English and Hinglish
scam SMS that Telugu speakers actually receive.

1. The donor installs "SMS Backup & Restore" (or any exporter that writes XML or CSV) and exports **their
   own** inbox. They send the file to you directly, never through a group.
2. Consent first (template below). Give each donor a code (`d01`, `d02`, …), never their name.
3. Run:
   ```powershell
   .\.venv\Scripts\python.exe -I data\import_sms.py data\raw\d01.xml data\raw\d01.csv --donor d01
   ```
   It keeps only business senders (TRAI headers such as `JD-HDFCBK-S`) and short codes, drops
   personal numbers and sent messages, runs `clean.py`, and records the sender header in
   `campaign_id` (`hdr-HDFCBK-S`). The header is the context signal blocker 3 needs.
4. Replace names by hand with `<NAME>`. Label every row (`LABELLING_GUIDE.md`). Then append it to
   `data/messages.csv` and run `validate.py`.
5. Delete the raw export once its rows are cleaned and labelled.

**Who:** you, family, friends, college classmates in AP and Telangana. Include older relatives:
they receive different scams (pension, electricity, KYC) and are Aagu's main users.

## 2. Forwarded scams (Telugu and Romanised Telugu)

Telugu scams arrive mostly on WhatsApp and through calls, not in SMS exports.

- **In-app:** the share-to-check flow gets an opt-in "donate this message" box (plan step 3). It shows
  the scrubbed text and sends only after a second tap.
- **Before the app ships:** donors forward suspicious WhatsApp messages to a project WhatsApp number
  you control. Write down the text only (no screenshots, no forwarder number), then run `clean.py`.
  Use `--include-personal` with `import_sms.py` only for messages a donor has picked out by hand.
- **Call scams** (digital arrest, "police case"): ask donors to write what was said, in their own words,
  in Telugu. Mark these `source=friend_share`, `category=digital_arrest`. They are real, but paraphrased:
  note it in the dataset card.

## 3. Community call-outs (ask, don't scrape)

- WhatsApp/Facebook groups for residents' associations, pensioners, alumni, NSS/NCC units: the admin
  posts the consent text and the donation number.
- r/IsThisAScamIndia moderators: ask them to pin a call-out. Reddit content itself stays off-limits until
  its terms are checked (`SOURCES.md`, section E).
- Telangana and AP police cyber-crime awareness posts: use them for **scam types and wording trends**,
  and ask before copying text (same rule as RBI and I4C).

## 4. Native-speaker rewrites (training only)

Once real English or Hinglish scams are collected, two native Telugu speakers rewrite a sample in
Telugu script and Romanised Telugu. These are `source=synthetic`, `synthetic=true`: **train only,
never test**. AI4Bharat Aksharantar (CC0/CC BY) can add a transliterated copy of each Telugu-script row.

## 5. Labelling and quality

- Two native-speaker labellers per Telugu row; report Cohen's kappa; a third breaks ties.
- Legit counts as much as scam: aim for about half legit (the false-alarm target is <1%).
- Test set = real rows only, split by `campaign_id`, newest campaigns held out.
- Targets from `DATASET_CARD.md`: 2,000 rows, ≥500 Telugu or Romanised Telugu.

## Consent text (adapt; have someone check it against India's DPDP Act, this is not legal advice)

> **Aagu AI – message donation.** We are building a free app that warns people about scam messages
> on their own phone. If you agree, we will use the messages you send us to train and test it. We remove
> phone numbers, OTPs, account numbers, emails and UPI IDs before saving, and names by hand. We keep
> only the cleaned text, never your name or number. Your donation code is ___. You can ask us to delete
> everything you gave at any time by sending this code. ☐ I agree.
>
> **ఆగు AI – సందేశ దానం.** *(Telugu version: have a native speaker translate the English text above;
> do not machine-translate consent.)*

## Hard negatives from registered senders

After `import_sms.py`, label the rows, then run `python data/header_report.py data/raw/d*.csv`. It lists, per
sender header, legit / scam / unsure counts and TRAI suffixes, and flags headers that are candidates for
`trusted_senders.tsv` (3+ legit rows, never a scam row, not promotional-only). Confirm a candidate on the
sender's own site or tool before changing its status. Legit rows from registered headers (bank, OTP, courier,
utility) are the hard negatives the model is missing today.

## Solo collection (current plan: no donors, own inbox only)

1. Export your own SMS with "SMS Backup & Restore" (XML) into `data/raw/`. That folder is gitignored; keep
   these rows there and never commit them.
2. `python -I data/import_sms.py data/raw/export.xml data/raw/self.csv --donor self`
   Only business headers and short codes are kept. For a scam that came from a mobile number, copy that one
   row in by hand instead of using `--include-personal` on the whole inbox.
3. Read every row. Mask by hand what `clean.py` misses: names, addresses, balances, order and tracking IDs.
   Then label it `scam` or `legit`.
4. Before looking at any score, move the newest month (by `collected_on`) to `data/raw/self_test.csv`.
   Never train on it.
5. `python data/header_report.py data/raw/self.csv` for sender candidates.
   `python -I ml/real_eval.py data/raw/self_test.csv` for the numbers. It puts stand-in digits back where
   `clean.py` masked them, because the phone sees real digits.

What this can and cannot show: your inbox is a good test for **false alarms** (bank, OTP, courier, telecom).
It will not give 250+ scams from different campaigns, so it cannot prove 95% **recall**. For the pitch, ask the
phone maker for an evaluation set or a pilot under NDA and score it with `real_eval.py`.

If masked rows are ever used for training, restore stand-ins there too, or the model learns the mask tokens.

