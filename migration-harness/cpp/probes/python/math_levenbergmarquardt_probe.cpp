#define main python_main
#include "math_levenbergmarquardt.cpp"
#undef main
#include "adapter.hpp"

int main() { return jqml_harness::store(python_main, "math_levenbergmarquardt"); }
