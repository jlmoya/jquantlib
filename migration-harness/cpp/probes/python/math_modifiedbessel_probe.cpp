#define main python_main
#include "math_modifiedbessel.cpp"
#undef main
#include "adapter.hpp"

int main() { return jqml_harness::store(python_main, "math_modifiedbessel"); }
