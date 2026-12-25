#define main python_main
#include "indexes_yoyfixing.cpp"
#undef main
#include "adapter.hpp"

int main() { return jqml_harness::store(python_main, "indexes_yoyfixing"); }
