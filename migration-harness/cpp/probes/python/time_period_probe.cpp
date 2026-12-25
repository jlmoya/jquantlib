#define main python_main
#include "time_period.cpp"
#undef main
#include "adapter.hpp"

int main() { return jqml_harness::store(python_main, "time_period"); }
