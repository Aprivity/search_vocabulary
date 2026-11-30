import sqlite3
import tempfile
import unittest
from pathlib import Path
from build_db import MOCK, make_db, signatures, clean_translation, read_csv


class BuildDbTests(unittest.TestCase):
    def test_mock_and_indices(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "dict.db"
            self.assertEqual(50, make_db(((w, p, t, 1) for w, p, t in MOCK), path))
            with sqlite3.connect(path) as db:
                self.assertEqual("ok", db.execute("PRAGMA integrity_check").fetchone()[0])
                words = db.execute("SELECT word_key FROM words WHERE word_key >= ? AND word_key < ? ORDER BY word_key LIMIT 5",
                                   ("listen", "listen\uffff")).fetchall()
                self.assertEqual([("listen",), ("listener",), ("listening",)], words)
                for typo in ("vocabulry", "vocabular", "ocabularY", "vcoabulary"):
                    sig = signatures(typo.lower()[:6])
                    values = ",".join("?" for _ in sig)
                    keys = db.execute(f"""SELECT word_key FROM words WHERE spell_prefix IN (
                        SELECT prefix FROM spell_index WHERE signature IN ({values}))
                        AND word_length BETWEEN ? AND ?""",
                        (*sig, len(typo) - 1, len(typo) + 1)).fetchall()
                    self.assertIn(("vocabulary",), keys)

    def test_bundled_asset(self):
        path = Path(__file__).resolve().parents[1] / "app/src/main/assets/dict.db"
        with sqlite3.connect(f"file:{path}?mode=ro", uri=True) as db:
            self.assertEqual("ok", db.execute("PRAGMA integrity_check").fetchone()[0])
            self.assertEqual(1, db.execute("PRAGMA user_version").fetchone()[0])
            self.assertGreaterEqual(db.execute("SELECT count(*) FROM words").fetchone()[0], 50)
            self.assertTrue(db.execute("SELECT 1 FROM words WHERE word_key='listen'").fetchone())

    def test_cleaning(self):
        self.assertEqual("a\nb\nc", clean_translation(r"a\nb\nc\nd"))
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "source.csv"
            path.write_text("word,phonetic,translation,frq,bnc\nTest,/test/,测试,100,90\nTEST,,更优,1,2\ninvalid!,,无效,1,1\n", encoding="utf-8")
            out = Path(directory) / "dict.db"
            self.assertEqual(1, make_db(read_csv(path), out))
            with sqlite3.connect(out) as db:
                self.assertEqual(("test", "更优", 1), db.execute("SELECT word_key,translation,frequency FROM words").fetchone())


if __name__ == "__main__":
    unittest.main()
