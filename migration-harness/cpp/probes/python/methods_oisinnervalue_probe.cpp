#define main python_main
#include "methods_oisinnervalue.cpp"
#undef main
#include "adapter.hpp"

int main() { return jqml_harness::store(python_main, "methods_oisinnervalue"); }
