// Lets a probe of PQuantLib run here unchanged. It prints one JSON object; every entry of it becomes a case whose
// expected value is that entry. NaN and the infinities are no JSON; they are stored as strings.

#ifndef JQUANTLIB_HARNESS_PYTHON_ADAPTER_HPP
#define JQUANTLIB_HARNESS_PYTHON_ADAPTER_HPP

#include "../common.hpp"
#include <ql/version.hpp>
#include <iostream>
#include <regex>
#include <sstream>

namespace jqml_harness {

inline int store(int (*probe)(), const std::string& name) {
    std::ostringstream printed;
    std::streambuf* const console = std::cout.rdbuf(printed.rdbuf());
    const int code = probe();
    std::cout.rdbuf(console);
    if (code != 0)
        return code;
    ReferenceWriter out("python/" + name, QL_VERSION, "python/" + name + "_probe.cpp");
    static const std::regex noJson(R"(([:\[,]\s*)(-?(NaN|Infinity)))");
    const json document = json::parse(std::regex_replace(printed.str(), noJson, "$1\"$2\""));
    for (const auto& entry : document.items())
        out.addCase(entry.key(), json::object(), entry.value());
    out.write();
    return 0;
}

} // namespace jqml_harness

#endif
