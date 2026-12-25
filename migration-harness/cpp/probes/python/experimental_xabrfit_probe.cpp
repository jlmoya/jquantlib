#define main python_main
#include "experimental_xabrfit.cpp"
#undef main
#include "adapter.hpp"

int main() { return jqml_harness::store(python_main, "experimental_xabrfit"); }
