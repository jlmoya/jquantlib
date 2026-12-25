#define main python_main
#include "experimental_onefactormodels.cpp"
#undef main
#include "adapter.hpp"

int main() { return jqml_harness::store(python_main, "experimental_onefactormodels"); }
