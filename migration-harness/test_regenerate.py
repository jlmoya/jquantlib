"""A failed probe must identify the unstable file even after its temporary directory is gone."""
import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from regenerate import differences, run_probe


class DifferenceTest(unittest.TestCase):
    def test_repeated_nested_names_preserve_every_value(self):
        def fits(first, second):
            return [{"name": "fits", "values": [
                {"name": "flat", "kind": "svi", "params": [first]},
                {"name": "flat", "kind": "sabr", "params": [second]},
            ]}]

        changed = list(differences(fits(1, 2), fits(2, 4)))
        self.assertEqual(changed, [("/fits/values[0]/params[0]", 0.5), ("/fits/values[1]/params[0]", 0.5)])

    def test_removed_duplicate_is_a_structural_difference(self):
        row = {"name": "flat", "price": 1}
        self.assertEqual(list(differences([row, row], [row], "/fits")), [("/fits", None)])

    def test_unique_names_still_identify_reordered_values(self):
        old = [{"name": "a", "price": 1}, {"name": "b", "price": 3}]
        new = [old[1], {"name": "a", "price": 2}]
        self.assertEqual(list(differences(old, new)), [("/a/price", 0.5)])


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
