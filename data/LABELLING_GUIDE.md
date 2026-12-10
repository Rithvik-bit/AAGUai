# Labelling guide (one page)

Every message gets **one label, one category, one language**. When in doubt, `unsure`.
Never guess `legit` to make the numbers look nicer: false calm is worse than `unsure`.

## 1. Label

| Label   | Use when |
|---------|----------|
| `scam`  | Asks for money, OTP, PIN, card, KYC, a remote-access app, or a click, under false pretences. |
| `legit` | From a real business or person, verified (sender ID matches, no ask outside normal flow). |
| `unsure`| Cannot verify sender, or it could be marketing. Kept, but out of train/test for now. |

**Hard negatives matter most.** Real bank alerts, OTPs, delivery updates, loan offers,
electricity-bill reminders. Collect as many as scams: they decide the false-alarm rate.

## 2. Category

`bank_kyc` · `lottery_prize` · `job_offer` · `investment` · `digital_arrest` ·
`delivery` · `utility_bill` · `loan` · `otp` · `transaction_alert` · `personal` ·
`marketing` · `other`

Legit messages use the same list (a real `delivery` update is `legit` + `delivery`).

## 3. Language

| Code      | Meaning |
|-----------|---------|
| `te`      | Telugu script |
| `te-Latn` | Romanised Telugu ("mee account block avtundi") |
| `en`      | English |
| `hi`      | Hindi (any script) |
| `mixed`   | Two or more of the above in one message |

## 4. Campaign ID

Same scam template with small changes (name, amount, link) = same `campaign_id`
(e.g. `kyc-sbi-2026-12`). Whole campaign goes to train **or** test, never both.
Legit messages: use the sender, e.g. `legit-hdfc-alerts`.

## 5. Cleaning (before saving, no exceptions)

Run `python data/clean.py`. It replaces phone numbers, OTPs, account/card numbers,
emails and UPI IDs with `<PHONE>`, `<OTP>`, `<ACCOUNT>`, `<EMAIL>`, `<UPI>`.
**Names are not caught automatically**: replace them by hand with `<NAME>`.
Keep links, amounts and wording: they are the signal.

## 6. Synthetic messages

Anything you wrote or generated yourself: `synthetic=true`. Never in the test set.

## 7. Consent

Only messages the owner agreed to share, public advisories, or datasets whose licence
you checked. Record which in `source`.

## Worked examples

| Text (cleaned) | label | category | language |
|---|---|---|---|
| `Dear customer your SBI acct will be blocked today. Update PAN: http://sbi-kyc.co/x` | scam | bank_kyc | en |
| `మీ ఖాతాలో Rs.5000 జమ అయింది. Avl bal Rs.12,340` from a verified bank sender | legit | transaction_alert | mixed |
| `<OTP> is your OTP for login. Do not share it with anyone.` | legit | otp | en |
| `Mumbai police nundi call. Mee meeda case undi, video call lo undandi` | scam | digital_arrest | te-Latn |
| `Pre-approved loan of Rs 2 lakh, apply now` from unknown sender | unsure | loan | en |
