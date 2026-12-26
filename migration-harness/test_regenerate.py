"""A failed probe must identify the unstable file even after its temporary directory is gone."""
import math
import subprocess
import sys
import tempfile
import unittest
from contextlib import redirect_stderr, redirect_stdout
from io import StringIO
from pathlib import Path
from unittest.mock import patch

from regenerate import case_differences, differences, main, run_probe, strip_timestamp


class DifferenceTest(unittest.TestCase):
    def test_missing_cases_differ_from_explicit_null_or_empty_cases(self):
        for document in ({"cases": None}, {"cases": []}):
            self.assertEqual(list(case_differences({}, document)), [("/cases", None)])
            self.assertEqual(list(case_differences(document, {})), [("/cases", None)])
        self.assertEqual(list(case_differences({}, {"generated_at": "later"})), [])

    def test_missing_null_field_in_repeated_rows_keeps_its_index(self):
        row = {"name": "flat"}
        before = {"cases": [{"name": "fits", "values": [dict(row, max_error=None), row]}]}
        after = {"cases": [{"name": "fits", "values": [row, dict(row, max_error=None)]}]}
        self.assertEqual(list(case_differences(before, after)),
                         [("/fits/values[0]/max_error", None), ("/fits/values[1]/max_error", None)])

    def test_zero_sign_is_a_change_without_a_numeric_distance(self):
        for zero in (0.0, 0):
            self.assertEqual(list(differences(-0.0, zero)), [("", None)])
            self.assertEqual(list(differences(zero, -0.0)), [("", None)])
            self.assertEqual(list(differences(zero, 0.0)), [])
        self.assertEqual(list(differences(-0.0, -0.0)), [])

    def test_boolean_flags_are_distinct_from_numbers(self):
        for flag, number in [(True, 1), (False, 0), (True, 1.0), (False, -0.0)]:
            with self.subTest(flag=flag, number=number):
                self.assertEqual(list(differences({"fails": flag}, {"fails": number})), [("/fails", None)])
                self.assertEqual(list(differences(number, flag)), [("", None)])
                self.assertEqual(list(differences(flag, flag)), [])
        self.assertEqual(list(differences(False, True)), [("", None)])
        self.assertEqual(list(differences(1, 1.0)), [])

    def test_large_integers_do_not_pass_through_double(self):
        huge = 10**400
        for old, new, size in [(huge, 1, 1.0), (1.0, -huge, 1.0), (huge, -huge, 2.0),
                               (2**63 - 1, float(2**63), 2**-63), (2**63, 2**63 - 1, 2**-63)]:
            with self.subTest(old=old, new=new):
                self.assertEqual(list(differences(old, new)), [("", size)])
        self.assertEqual(list(differences(huge, huge)), [])
        [(path, size)] = differences(huge, huge + 1)
        self.assertEqual(path, "")
        self.assertGreater(size, 0)
        self.assertEqual(f"{size:.1e}", "1.0e-400")

    def test_finite_moves_keep_the_scale_and_small_differences(self):
        largest = sys.float_info.max
        previous = math.nextafter(largest, 0.0)
        for old, new, size in [(1.79e308, -1.79e308, 2.0), (-largest, largest / 2, 1.5),
                               (largest, previous, (largest - previous) / largest),
                               (0.0, math.ulp(0.0), 100 * math.ulp(0.0)), (-0.001, 0.001, 0.2)]:
            with self.subTest(old=old, new=new):
                self.assertEqual(list(differences(old, new)), [("", size)])

    def test_nonfinite_changes_have_no_numeric_distance(self):
        specials = (math.nan, math.inf, -math.inf)
        for value in specials:
            self.assertEqual(list(differences(value, value)), [])
            for other in (12, 10**400, 0.0, None, *specials):
                if value is other:
                    continue
                with self.subTest(value=value, other=other):
                    self.assertEqual(list(differences(value, other)), [("", None)])
                    self.assertEqual(list(differences(other, value)), [("", None)])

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


class CommandLineTest(unittest.TestCase):
    def test_rejects_nonpositive_runs_before_discovery(self):
        for option in ("--runs=0", "--runs=-2"):
            with self.subTest(option=option), patch.object(sys, "argv", ["regenerate.py", option]), \
                    patch.object(Path, "rglob") as discover, redirect_stderr(StringIO()) as error:
                with self.assertRaises(SystemExit) as exit_code:
                    main()
                self.assertEqual(exit_code.exception.code, 2)
                self.assertIn("--runs must be positive", error.getvalue())
                discover.assert_not_called()

    def test_rejects_nonpositive_jobs_before_discovery(self):
        for option in ("--jobs=0", "--jobs=-2"):
            with self.subTest(option=option), patch.object(sys, "argv", ["regenerate.py", option]), \
                    patch.object(Path, "rglob") as discover, redirect_stderr(StringIO()) as error:
                with self.assertRaises(SystemExit) as exit_code:
                    main()
                self.assertEqual(exit_code.exception.code, 2)
                self.assertIn("--jobs must be positive", error.getvalue())
                discover.assert_not_called()

    def run_cli(self, options, before, after):
        def write(args, *, cwd, **kwargs):
            target = cwd / "references" / "case.json"
            target.parent.mkdir()
            target.write_text(after)
            return subprocess.CompletedProcess(args, 0)

        with tempfile.TemporaryDirectory() as tmp, patch("regenerate.HARNESS", Path(tmp)):
            source = Path(tmp) / "cpp/probes/example_probe.cpp"
            source.parent.mkdir(parents=True)
            source.touch()
            binary = Path(tmp) / "cpp/build/probes/example_probe"
            binary.parent.mkdir(parents=True)
            binary.touch(mode=0o755)
            reference = Path(tmp) / "references/case.json"
            reference.parent.mkdir()
            reference.write_text(before)
            with patch.object(sys, "argv", ["regenerate.py", *options]), \
                    patch.object(subprocess, "run", side_effect=write) as run:
                main()
                return run.call_count

    def test_positive_runs_and_default(self):
        document = '{"cases": [1]}'
        for options, count in [([], 3), (["--runs=1"], 1), (["--runs=3"], 3), (["--runs=4"], 4)]:
            with self.subTest(options=options), redirect_stdout(StringIO()):
                self.assertEqual(self.run_cli(options, document, document), count)

    def test_report_preserves_bare_negative_zero_and_exact_integers(self):
        for old, new, report in [
            ("-0", "0", "1 values, not a number: [0]"),
            ("0.0", "-0", "1 values, not a number: [0]"),
            ("-0", "-0.0", "0 values"),
            ("9223372036854775807", "9223372036854775806", "1 values, largest move 1.1e-19 at [0]"),
        ]:
            with self.subTest(old=old, new=new), redirect_stdout(StringIO()) as output:
                with self.assertRaises(SystemExit) as exit_code:
                    self.run_cli([], '{"cases": [' + old + ']}', '{"cases": [' + new + ']}')
                self.assertEqual(exit_code.exception.code, 1)
                self.assertIn("case.json: " + report, output.getvalue())


class ProbeTest(unittest.TestCase):
    def test_nonpositive_runs_return_a_problem_without_running_the_probe(self):
        with tempfile.TemporaryDirectory() as root, patch.object(subprocess, "run") as run:
            for count in (0, -1):
                with self.subTest(count=count):
                    files, problem = run_probe(Path("example_probe"), count, 5, Path(root))
                    self.assertEqual(files, {})
                    self.assertIn("positive", problem)
            run.assert_not_called()

    def run_documents(self, documents):
        documents = iter(documents)

        def write(args, *, cwd, **kwargs):
            target = cwd / "references" / "case.json"
            target.parent.mkdir()
            target.write_text(next(documents))
            return subprocess.CompletedProcess(args, 0)

        with patch.object(subprocess, "run", write), tempfile.TemporaryDirectory() as root:
            return run_probe(Path("example_probe"), 3, 5, Path(root))[1]

    def run_values(self, values):
        return self.run_documents(f'{{\n  "generated_at": "example_probe.{i}",\n  "cases": [{value}]\n}}\n'
                                  for i, value in enumerate(values))

    def test_only_timestamp_changes(self):
        self.assertIsNone(self.run_values(iter([1, 1, 1])))

    def test_compact_timestamp_does_not_hide_changed_cases(self):
        first = '{"generated_at":"old","cases":[1]}'
        second = '{"generated_at":"new","cases":[1]}'
        third = '{"generated_at":"new","cases":[2]}'
        self.assertEqual(strip_timestamp(first), strip_timestamp(second))
        self.assertNotEqual(strip_timestamp(first), strip_timestamp(third))
        failure = self.run_documents([first, second, third])
        self.assertIsNotNone(failure)
        self.assertIn("run 3 in case.json at line 1", failure)
        self.assertIn("[1]", failure)
        self.assertIn("[2]", failure)

    def test_nested_timestamp_reports_the_original_line(self):
        first = '{\n  "generated_at": "old",\n  "cases": [\n    {"generated_at": "a"}\n  ]\n}'
        second = first.replace('"old"', '"new"').replace('"a"', '"b"')
        failure = self.run_documents([first, second, second])
        self.assertIsNotNone(failure)
        self.assertIn("run 2 in case.json at line 4", failure)
        self.assertIn('"generated_at": "a"', failure)
        self.assertIn('"generated_at": "b"', failure)

    def test_timestamp_filter_preserves_other_text(self):
        first = r'{"cases":[{"name":"\"}]","generated_at":"a"}],"generated_at": "old","generated_by":"probe"}'
        second = first.replace('"old"', '"new"')
        self.assertEqual(strip_timestamp(first), strip_timestamp(second))
        for changed in (second.replace('"a"', '"b"'), second.replace(': "new"', ':"new"'),
                        second.replace('[{', '[ {'), second.replace('"probe"', '"other"')):
            with self.subTest(changed=changed):
                self.assertNotEqual(strip_timestamp(first), strip_timestamp(changed))

    def test_last_run_changes(self):
        failure = self.run_values(iter([1, 1, 2]))
        self.assertIn("run 3", failure)
        self.assertIn("case.json", failure)
        self.assertIn("[1]", failure)
        self.assertIn("[2]", failure)


if __name__ == "__main__":
    unittest.main()
