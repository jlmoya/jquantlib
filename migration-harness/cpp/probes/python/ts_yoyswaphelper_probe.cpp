#define main python_main
#include "ts_yoyswaphelper.cpp"
#undef main
#include "adapter.hpp"

int main() { return jqml_harness::store(python_main, "ts_yoyswaphelper"); }
