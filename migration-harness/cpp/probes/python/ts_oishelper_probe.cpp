#define main python_main
#include "ts_oishelper.cpp"
#undef main
#include "adapter.hpp"

int main() { return jqml_harness::store(python_main, "ts_oishelper"); }
