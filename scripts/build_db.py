#!/usr/bin/env python3
"""Build QuickDict's compact, indexed offline dictionary from ECDICT CSV."""
import argparse
import csv
from contextlib import closing
import re
import sqlite3
from pathlib import Path

DEFAULT_OUTPUT = Path(__file__).resolve().parents[1] / "app/src/main/assets/dict.db"
SCHEMA = """
PRAGMA user_version=1;
CREATE TABLE words (
    word_key TEXT PRIMARY KEY, word TEXT NOT NULL, phonetic TEXT NOT NULL,
    translation TEXT NOT NULL, frequency INTEGER NOT NULL,
    spell_prefix TEXT NOT NULL, word_length INTEGER NOT NULL
) WITHOUT ROWID;
CREATE TABLE spell_index (
    signature TEXT NOT NULL, prefix TEXT NOT NULL,
    PRIMARY KEY(signature, prefix)
) WITHOUT ROWID;
CREATE INDEX words_spell ON words(spell_prefix, word_length, word_key);
"""
# Original short definitions for development, not the ECDICT corpus.
MOCK = [
    ("abandon", "əˈbændən", "v. 放弃；遗弃"),
    ("ability", "əˈbɪləti", "n. 能力；才能"),
    ("absolutely", "ˈæbsəluːtli", "adv. 完全地；绝对地"),
    ("accommodate", "əˈkɒmədeɪt", "v. 容纳；适应"),
    ("accurate", "ˈækjərət", "adj. 准确的"),
    ("achieve", "əˈtʃiːv", "v. 达到；实现"),
    ("adapt", "əˈdæpt", "v. 适应；改编"),
    ("adjust", "əˈdʒʌst", "v. 调整；适应"),
    ("advantage", "ədˈvɑːntɪdʒ", "n. 优点；优势"),
    ("affect", "əˈfekt", "v. 影响"),
    ("analysis", "əˈnæləsɪs", "n. 分析"),
    ("analyze", "ˈænəlaɪz", "v. 分析"),
    ("approach", "əˈprəʊtʃ", "n. 方法；v. 接近"),
    ("appropriate", "əˈprəʊpriət", "adj. 合适的"),
    ("attention", "əˈtenʃən", "n. 注意；关注"),
    ("benefit", "ˈbenɪfɪt", "n. 益处；v. 受益"),
    ("challenge", "ˈtʃælɪndʒ", "n. 挑战"),
    ("clarify", "ˈklærəfaɪ", "v. 阐明；澄清"),
    ("comprehend", "ˌkɒmprɪˈhend", "v. 理解"),
    ("concentrate", "ˈkɒnsəntreɪt", "v. 集中注意力"),
    ("consequence", "ˈkɒnsɪkwəns", "n. 后果"),
    ("consider", "kənˈsɪdə", "v. 考虑"),
    ("contrast", "ˈkɒntrɑːst", "n. 对比；v. 对照"),
    ("contribute", "kənˈtrɪbjuːt", "v. 贡献；促成"),
    ("convenient", "kənˈviːniənt", "adj. 方便的"),
    ("crucial", "ˈkruːʃəl", "adj. 至关重要的"),
    ("define", "dɪˈfaɪn", "v. 定义"),
    ("demonstrate", "ˈdemənstreɪt", "v. 证明；展示"),
    ("determine", "dɪˈtɜːmɪn", "v. 确定；决定"),
    ("efficient", "ɪˈfɪʃənt", "adj. 高效的"),
    ("emphasize", "ˈemfəsaɪz", "v. 强调"),
    ("evaluate", "ɪˈvæljueɪt", "v. 评估"),
    ("evidence", "ˈevɪdəns", "n. 证据"),
    ("experience", "ɪkˈspɪəriəns", "n. 经验；经历"),
    ("familiar", "fəˈmɪliə", "adj. 熟悉的"),
    ("focus", "ˈfəʊkəs", "v. 集中；n. 焦点"),
    ("identify", "aɪˈdentɪfaɪ", "v. 识别；确认"),
    ("interpret", "ɪnˈtɜːprɪt", "v. 解释；口译"),
    ("listen", "ˈlɪsən", "v. 听；倾听"),
    ("listener", "ˈlɪsənə", "n. 听众"),
    ("listening", "ˈlɪsənɪŋ", "n. 听力；倾听"),
    ("maintain", "meɪnˈteɪn", "v. 保持；维护"),
    ("obtain", "əbˈteɪn", "v. 获得"),
    ("participate", "pɑːˈtɪsɪpeɪt", "v. 参与"),
    ("perspective", "pəˈspektɪv", "n. 视角；观点"),
    ("pronunciation", "prəˌnʌnsiˈeɪʃən", "n. 发音"),
    ("recognize", "ˈrekəɡnaɪz", "v. 认出；承认"),
    ("significant", "sɪɡˈnɪfɪkənt", "adj. 重要的；显著的"),
    ("strategy", "ˈstrætədʒi", "n. 策略"),
    ("vocabulary", "vəˈkæbjələri", "n. 词汇"),
]
WORD_RE = re.compile(r"[a-z][a-z' -]{0,63}\Z")


def signatures(prefix):
    return {prefix, *(prefix[:i] + prefix[i + 1:] for i in range(len(prefix)))}


def clean_translation(value):
    # ECDICT commonly stores escaped line breaks as literal backslash-n.
    value = value.replace(r"\n", "\n").replace(r"\r", "\n")
    lines = [" ".join(line.split()) for line in value.splitlines() if line.strip()]
    return "\n".join(lines[:3])[:600]


def rank(row):
    ranks = []
    for field in ("frq", "bnc"):
        try:
            value = int(row.get(field) or 0)
            if value > 0:
                ranks.append(value)
        except ValueError:
            pass
    return min(ranks, default=2_147_483_647)


def read_csv(path):
    with open(path, encoding="utf-8-sig", newline="") as stream:
        reader = csv.DictReader(stream)
        if not reader.fieldnames or not {"word", "translation"} <= set(reader.fieldnames):
            raise ValueError("Expected ECDICT CSV columns word and translation")
        for row in reader:
            yield (row.get("word") or "", row.get("phonetic") or "",
                   row.get("translation") or "", rank(row))


def make_db(rows, output, max_words=None):
    output = Path(output)
    output.parent.mkdir(parents=True, exist_ok=True)
    temp = output.with_name(output.name + ".tmp")
    temp.unlink(missing_ok=True)
    try:
        with closing(sqlite3.connect(temp)) as db:
            db.executescript(SCHEMA)
            batch = []
            for word, phonetic, translation, frequency in rows:
                word = " ".join(word.split())
                key = word.lower()
                translation = clean_translation(translation)
                if not WORD_RE.fullmatch(key) or not translation:
                    continue
                phonetic = " ".join(phonetic.split()).strip("/")[:150]
                batch.append((key, word, phonetic, translation, frequency, key[:6], len(key)))
                if len(batch) >= 5000:
                    insert_words(db, batch)
                    batch.clear()
            insert_words(db, batch)
            if max_words is not None:
                if max_words < 1:
                    raise ValueError("max_words must be positive")
                db.execute("""DELETE FROM words WHERE word_key NOT IN
                    (SELECT word_key FROM words ORDER BY frequency, word_key LIMIT ?)""", (max_words,))
            count = db.execute("SELECT count(*) FROM words").fetchone()[0]
            if not count:
                raise ValueError("No usable dictionary entries were imported")
            # Index distinct prefixes rather than duplicating signatures for every word.
            prefixes = db.execute("SELECT DISTINCT spell_prefix FROM words")
            for prefix, in prefixes:
                db.executemany("INSERT OR IGNORE INTO spell_index VALUES (?, ?)",
                               ((sig, prefix) for sig in signatures(prefix)))
            db.commit()
            db.execute("ANALYZE")
            db.execute("VACUUM")
            if db.execute("PRAGMA integrity_check").fetchone()[0] != "ok":
                raise ValueError("Failed dictionary integrity check")
        temp.replace(output)
        return count
    finally:
        temp.unlink(missing_ok=True)


def insert_words(db, batch):
    db.executemany("""INSERT INTO words VALUES (?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT(word_key) DO UPDATE SET word=excluded.word,
        phonetic=excluded.phonetic, translation=excluded.translation,
        frequency=excluded.frequency WHERE excluded.frequency < words.frequency""", batch)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("csv", nargs="?", type=Path, help="Path to ECDICT CSV")
    parser.add_argument("--mock", action="store_true", help="Generate 50 sample words")
    parser.add_argument("--output", "-o", type=Path, default=DEFAULT_OUTPUT)
    parser.add_argument("--max-words", type=int, help="Keep N highest-ranked words (frequency ranks, then alphabetically)")
    args = parser.parse_args()
    if args.mock == bool(args.csv):
        parser.error("Choose either --mock or an ECDICT CSV file")
    rows = ((w, p, t, i + 1) for i, (w, p, t) in enumerate(MOCK)) if args.mock else read_csv(args.csv)
    if args.mock and args.max_words is not None:
        parser.error("--mock always generates exactly 50 words")
    count = make_db(rows, args.output, args.max_words)
    print(f"{count:,} words -> {args.output} ({args.output.stat().st_size:,} bytes)")


if __name__ == "__main__":
    main()
