#define main python_main
#include "inst_overnightswap.cpp"
#undef main
#include "adapter.hpp"

int main() { return jqml_harness::store(python_main, "inst_overnightswap"); }
