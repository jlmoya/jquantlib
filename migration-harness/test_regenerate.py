"""A failed probe must identify the unstable file even after its temporary directory is gone."""
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from regenerate import run_probe


class ProbeTest(unittest.TestCase):
    def run_values(self, values):
        def write(args, *, cwd, **kwargs):
            target = cwd / "references" / "case.json"
            target.parent.mkdir()
            value = next(values)
            target.write_text(f'{{\n  "generated_at": "{cwd.name}",\n  "cases": [{value}]\n}}\n')
            return subprocess.CompletedProcess(args, 0)

        with patch.object(subprocess, "run", write), tempfile.TemporaryDirectory() as root:
            return run_probe(Path("example_probe"), 3, 5, Path(root))[1]

    def test_only_timestamp_changes(self):
        self.assertIsNone(self.run_values(iter([1, 1, 1])))

    def test_last_run_changes(self):
        failure = self.run_values(iter([1, 1, 2]))
        self.assertIn("run 3", failure)
        self.assertIn("case.json", failure)
        self.assertIn("[1]", failure)
        self.assertIn("[2]", failure)


if __name__ == "__main__":
    unittest.main()
