"""Python mirror of core's trusted-sender layer (SenderCheck + TextAnalyzer.senderTrust).

Used by ml/real_eval.py so accuracy is measured on what the app actually does, sender layer
included. Parity with Kotlin is enforced by the shared fixture core/src/test/resources/ai/aagu/core/
sender/trust_cases.tsv (see ml/tests/test_trust.py).
"""
from __future__ import annotations

import re
from dataclasses import dataclass
from pathlib import Path

sys_path = Path(__file__).resolve().parent
import sys  # noqa: E402

sys.path.insert(0, str(sys_path))
from features import URL_RE, _prepare, classify_host, extract, host_of  # noqa: E402

TABLE = Path(__file__).resolve().parents[1] / "core/src/main/resources/ai/aagu/core/sender/trusted_senders.tsv"
HEADER = re.compile(r"^(?:([A-Za-z]{2})-)?([A-Za-z0-9]{3,11})(?:-([PSTGpstg]))?$")
PHONE_LIKE = re.compile(r"^[+0-9\s().-]{3,24}$")
SHORT = re.compile(r"^[0-9]{3,6}$")
TRUSTABLE = {"T", "S", "G", ""}


@dataclass(frozen=True)
class Entity:
    header: str
    entity: str
    status: str
    domains: tuple[str, ...]

    @property
    def grants_trust(self) -> bool:
        return self.status in {"confirmed", "listed"}


def load_table(path: Path = TABLE) -> dict[str, Entity]:
    out = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line.strip() or line.startswith("#"):
            continue
        c = line.split("\t")
        out[c[0].strip().upper()] = Entity(c[0].strip().upper(), c[1].strip(), c[2].strip(),
                                           tuple(d.strip().lower() for d in c[3].split(",") if d.strip()))
    return out


@dataclass(frozen=True)
class Sender:
    kind: str                 # header | mobile | short | unknown
    suffix: str = ""          # P S T G or "" (no suffix)
    entity: Entity | None = None

    @property
    def trusted(self) -> bool:
        return self.kind == "header" and self.entity is not None and self.entity.grants_trust and self.suffix in TRUSTABLE


def parse_sender(sender: str | None, table: dict[str, Entity]) -> Sender:
    raw = (sender or "").strip()
    if not raw:
        return Sender("unknown")
    if PHONE_LIKE.match(raw):
        digits = "".join(ch for ch in raw if ch.isdigit())
        if 10 <= len(digits) <= 13:
            return Sender("mobile")
        if SHORT.match(digits) and len(digits) == len(raw):
            return Sender("short")
    s = raw.replace(" ", "")
    m = HEADER.match(s)
    if not m:
        return Sender("unknown")
    entity = table.get(m.group(2).upper())
    if not m.group(1) and entity is None:
        return Sender("unknown")
    return Sender("header", (m.group(3) or "").upper(), entity)


def sender_trust(sender: Sender, text: str) -> str:
    """EXCUSED, MISMATCH or NONE, as TextAnalyzer.senderTrust."""
    if not sender.trusted:
        return "NONE"
    domains = sender.entity.domains
    t = _prepare(text)
    hosts = [(classify_host(m.group(0)), host_of(m.group(0))) for m in URL_RE.finditer(t)]
    own = all(k in ("bank_in", "gov") or any(h == d or h.endswith("." + d) for d in domains) for k, h in hosts)
    tags = extract(text)[1]
    if own and "#phone" not in tags and "#tld_cheap" not in tags:
        return "EXCUSED"
    if hosts and not own:
        return "MISMATCH"
    return "NONE"
