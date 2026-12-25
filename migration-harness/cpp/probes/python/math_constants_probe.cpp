#define main python_main
#include "math_constants.cpp"
#undef main
#include "adapter.hpp"

int main() { return jqml_harness::store(python_main, "math_constants"); }
