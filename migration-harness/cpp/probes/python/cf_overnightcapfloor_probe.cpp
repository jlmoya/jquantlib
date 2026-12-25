#define main python_main
#include "cf_overnightcapfloor.cpp"
#undef main
#include "adapter.hpp"

int main() { return jqml_harness::store(python_main, "cf_overnightcapfloor"); }
