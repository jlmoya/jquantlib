#define main python_main
#include "pe_cdsengines.cpp"
#undef main
#include "adapter.hpp"

int main() { return jqml_harness::store(python_main, "pe_cdsengines"); }
