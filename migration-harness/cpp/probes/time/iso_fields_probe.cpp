#include <ql/errors.hpp>
#include <ql/version.hpp>
#include <ql/utilities/dataparsers.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("time/iso_fields", QL_VERSION, "iso_fields_probe");
    for (const std::string& text : {
            "", "2024-1-1", "2024-01-01 ", "2024/01/01", "2024-0101-", "xxxx-xx-xx",
            "2024-xx-01", "2024-01-xx", "    -01-01", "2024-  -01", "2024---01", "2024-00-15",
            "2024-13-15", "1900-01-01", "2200-01-01", "1900-13-32", "0024-01-01", "2024-02-30",
            "2023-02-29", "2024-01-00", "2024-01-32", "-999-01-01", "+999-01-01", "2024-+1-+2",
            "2024--1-01", "2024-01--1", " 999-01-01", "2024- 1- 2", "2024-1x-2x", "20x4-01-01",
            "2024-01-1 ", "2024-\t2-29", "2024-01-+x", "2024-01-02"}) {
        const json input = {{"text", text}};
        try {
            out.addCase("iso " + text, input, DateParser::parseISO(text).serialNumber());
        } catch (const std::invalid_argument&) {
            // std::stoi messages differ between standard libraries.
            out.addCase("iso " + text, input, "invalid_argument");
        } catch (const Error& e) {
            out.addCase("iso " + text, input, e.what());
        }
    }
    out.write();
}
