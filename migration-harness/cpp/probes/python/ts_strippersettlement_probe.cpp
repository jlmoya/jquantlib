#define main python_main
#include "ts_strippersettlement.cpp"
#undef main
#include "adapter.hpp"

int main() { return jqml_harness::store(python_main, "ts_strippersettlement"); }
