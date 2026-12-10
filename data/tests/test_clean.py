import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from clean import clean_text  # noqa: E402


def test_phone_numbers():
    assert clean_text("Call 9876543210 now") == "Call <PHONE> now"
    assert clean_text("call +91 98765 43210") == "call <PHONE>"
    assert clean_text("ph: 09876543210") == "ph: <PHONE>"


def test_otp_both_orders():
    assert clean_text("482913 is your OTP for login") == "<OTP> is your OTP for login"
    assert clean_text("Your verification code: 7731") == "Your verification code: <OTP>"


def test_accounts_and_cards():
    assert clean_text("A/c XX1234 debited") == "A/c <ACCOUNT> debited"
    assert clean_text("card 4111 1111 1111 1111 blocked") == "card <ACCOUNT> blocked"
    assert clean_text("acct 123456789012") == "acct <ACCOUNT>"


def test_email_and_upi():
    assert clean_text("mail ravi.k@gmail.com") == "mail <EMAIL>"
    assert clean_text("pay to ravi123@okaxis") == "pay to <UPI>"


def test_keeps_signals():
    text = "Rs.5,000 prize! Claim at http://sbi-kyc.co/a1234567890 today"
    assert clean_text(text) == text
    assert clean_text("₹ 49999 pending") == "₹ 49999 pending"


def test_telugu_untouched():
    text = "మీ ఖాతా బ్లాక్ అవుతుంది. వెంటనే KYC చేయండి"
    assert clean_text(text) == text
