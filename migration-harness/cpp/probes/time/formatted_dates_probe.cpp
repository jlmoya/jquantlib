#include <ql/version.hpp>
#include <ql/utilities/dataparsers.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

int main() {
    ReferenceWriter out("time/formatted_dates", QL_VERSION, "formatted_dates_probe");
    const auto check = [&](const std::string& input, const std::string& format) {
        const json inputs = {{"input", input}, {"format", format}};
        try {
            out.addCase(input, inputs, DateParser::parseFormatted(input, format).serialNumber());
        } catch (const std::exception& e) {
            out.addCase(input, inputs, e.what());
        }
    };
    check("16-Sep-2015", "%d-%b-%Y");
    check("Wednesday, September 16 2015", "%A, %B %d %Y");
    check("Wed Sep 16 15", "%a %b %d %y");
    check("Jan  9 99", "%b %e %y");
    check(" 9 Jan 99", "%e %b %y");
    check("2016-060", "%Y-%j");
    check("2015-366", "%Y-%j");
    check("2015-09-16", "%Y-%m-%d");
    check("20150916", "%Y%m%d");
    check("2015%09%16", "%Y%%%m%%%d");
    check("2015/09/16", "%Y-%m-%d");
    check("Tue, 16 Sep 2015", "%a, %d %b %Y");
    check("2015 Sep", "%Y %b");
    check("2015", "%Y");
    out.write();
}
