#define main python_main
#include "models_calibration.cpp"
#undef main
#include "adapter.hpp"

int main() { return jqml_harness::store(python_main, "models_calibration"); }
