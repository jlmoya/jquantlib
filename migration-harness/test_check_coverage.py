import unittest

from check_coverage import CPP_DECL


class CoverageDeclarationsTest(unittest.TestCase):
    def test_deprecated_definitions(self):
        header = """
            class [[deprecated("Use KrugerLog instead")]] DefaultLogCubic : public LogCubic {};
            class [[deprecated("Use KrugerLogMixedLinearCubic instead")]] DefaultLogMixedLinearCubic
                : public LogMixedLinearCubic {};
            class [[deprecated("Obsolete: do not use")]] BlackDeltaPremiumAdjustedSolverClass {};
            class [[deprecated("Obsolete: do not use")]] BlackDeltaPremiumAdjustedMaxStrikeClass {};
            template <class T> struct [[deprecated]] Legacy final {};
        """
        self.assertEqual(CPP_DECL.findall(header), [
            "DefaultLogCubic", "DefaultLogMixedLinearCubic", "BlackDeltaPremiumAdjustedSolverClass",
            "BlackDeltaPremiumAdjustedMaxStrikeClass", "Legacy"])

    def test_forward_declarations_and_aliases_are_not_classes(self):
        header = """
            class [[deprecated("Use another class")]] Forward;
            [[deprecated("Renamed to Tonar")]] typedef Tonar Tona;
            // class [[deprecated]] Comment {};
        """
        self.assertEqual(CPP_DECL.findall(header), [])


if __name__ == "__main__":
    unittest.main()
