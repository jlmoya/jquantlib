"""Run with python3 -m unittest discover -s migration-harness -p test_check_methods.py."""
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

import check_methods as gate


class MethodGateTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.source = self.root / "cpp"
        self.header = self.source / "ql" / "widget.hpp"
        self.header.parent.mkdir(parents=True)
        self.java = self.root / "module/src/main/java/Widget.java"
        self.java.parent.mkdir(parents=True)
        self.header.write_text("""
            template <class T> class Widget final : public Base<T> {
              public:
                Widget();
                double price() const { return helper(); }
                virtual double rate() const = 0;
              private:
                double helper();
            };
        """)

    def issues(self, code):
        self.java.write_text(code)
        return gate.audit(self.source, self.root, {})[1]

    def test_declarations_inheritance_and_records(self):
        self.assertEqual([], self.issues("""
            interface Parent { double rate(); }
            record Widget(double price) implements Parent {
                public double rate() { return 3; }
                // throw new UnsupportedOperationException();
                static final String message = "class Widget { double helper(); }";
            }
        """))
        self.assertEqual([], self.issues("""
            abstract class Parent<T> { public double getRate() { return 3; } }
            class Widget extends Parent<String> {
                @Override public double price() { return getRate(); }
            }
        """))

    def test_only_a_declaration_on_the_right_type_counts(self):
        issues = self.issues("""
            class Widget {
                public double rate() { return price(); }
                String text = "double price() { return 1; }";
                /* public double price() { return 2; } */
                class Other { public double price() { return 3; } }
            }
        """)
        self.assertIn("Widget.price", " ".join(issues))

    def test_stub_even_without_a_cpp_class(self):
        for body in ('throw new UnsupportedOperationException();',
                     'throw new IllegalStateException("no support");',
                     'if (true) throw new LibraryException("not yet implemented");',
                     'if (bad) throw new LibraryException("engine not available for exercise");',
                     'if (bad) throw new Exception("method not yet available");',
                     'if (bad) throw new Exception("not supported");',
                     '/* TODO implement */ return;',
                     '// TODO Auto-generated method stub\n',
                     'QL.require(false, "TODO");', 'throw new NotImplementedException();'):
            with self.subTest(body=body):
                issues = self.issues('class Widget { double rate() {return 0;} double price() {return 1;} }'
                                     'class Extra { void newMethod() {' + body + '} }')
                self.assertIn("newMethod", " ".join(issues))

    def test_an_exception_is_local_to_one_method_and_message(self):
        self.java.write_text('class Widget { double rate() {return 0;} '
                             'double price() { throw new LibraryException("not implemented"); } }')
        _, issues = gate.audit(self.source, self.root, {})
        self.assertIn("price", " ".join(issues))
        allowed = {("Widget.java", "price", 'throw new LibraryException("not implemented");'): 1}
        self.assertEqual([], gate.audit(self.source, self.root, allowed)[1])
        for altered in (self.java.read_text().replace("not implemented", "unimplemented"),
                        self.java.read_text().replace("return 0;", 'throw new LibraryException("not implemented");')):
            self.java.write_text(altered)
            self.assertTrue(gate.audit(self.source, self.root, allowed)[1])

    def test_uppercase_and_renamed_members(self):
        self.header.write_text("struct Array { double front(); double NPV(); };")
        self.assertEqual([], self.issues("record Array(double first, double npv) {}"))
        issues = self.issues("record Array(double last) {}")
        self.assertIn("Array.NPV", " ".join(issues))
        self.assertIn("Array.first", " ".join(issues))

    def test_stale_or_duplicated_refusal(self):
        refusal = 'throw new LibraryException("not implemented");'
        allowed = {("Widget.java", "price", refusal): 1}
        self.java.write_text("record Widget(double price, double rate) {}")
        self.assertIn("stale", " ".join(gate.audit(self.source, self.root, allowed)[1]))
        self.java.write_text("class Widget { double rate() {return 0;} double price() {"
                             + refusal + "} double price(int n) {" + refusal + "} }")
        self.assertIn("unreviewed", " ".join(gate.audit(self.source, self.root, allowed)[1]))

    def test_comments_in_guards_do_not_create_stubs(self):
        self.assertEqual([], self.issues("""
            class Widget {
                double rate() { return 1; }
                double price() { QL.require(rate()>0, /* TODO */ "invalid rate"); return 1; }
            }
        """))

    def test_declaration_only_exception_is_header_specific(self):
        self.header.write_text("struct MultiCurveBootstrap { void finalizeCalculation(); };")
        java = "class MultiCurveBootstrap {}"
        self.assertIn("MultiCurveBootstrap.finalizeCalculation", " ".join(self.issues(java)))
        original = self.source / "ql/termstructures/globalbootstrap.hpp"
        original.parent.mkdir()
        self.header.rename(original)
        self.assertEqual([], self.issues(java))

    def test_cli_and_default_submodule_layout(self):
        harness = self.root / "migration-harness"
        harness.mkdir()
        script = harness / "check_methods.py"
        shutil.copyfile(gate.__file__, script)
        (harness / "method-refusals.csv").write_text("file,method,statement,reason\n")
        self.java.write_text("record Widget(double price, double rate) {}")

        def run(*args):
            return subprocess.run([sys.executable, "-I", script, *args], cwd=self.root,
                                  capture_output=True, text=True)

        self.assertEqual(2, run().returncode)
        self.assertEqual(0, run("--source", self.source).returncode)
        (harness / "cpp").mkdir()
        self.source.rename(harness / "cpp/quantlib")
        self.assertEqual(0, run().returncode)
        self.java.write_text("record Widget(double rate) {}")
        failure = run()
        self.assertEqual(1, failure.returncode)
        self.assertIn("missing Widget.price", failure.stdout)

    def test_no_vacuous_pass(self):
        self.assertTrue(self.issues("class Other {}"))
        self.header.unlink()
        self.assertTrue(self.issues("class Widget {}"))


if __name__ == "__main__":
    unittest.main()
