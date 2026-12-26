// As in erf_probe.cpp, round from 50 decimal digits. The same grid occurs in every
// integration during calibration, so each ordinate needs only one evaluation.
#include <boost/math/special_functions/erf.hpp>
#include <boost/multiprecision/cpp_dec_float.hpp>
#include <cstdlib>
#include <map>

extern "C" {
    double cr_exp(double);
    double cr_sin(double);
    double cr_cos(double);
    double pow_shim_cr_pow(double, double);

    double exp(double x) noexcept(noexcept(::exp(x))) { return cr_exp(x); }
    double sin(double x) noexcept(noexcept(::sin(x))) { return cr_sin(x); }
    double cos(double x) noexcept(noexcept(::cos(x))) { return cr_cos(x); }
    double pow(double x, double y) noexcept(noexcept(::pow(x, y))) { return pow_shim_cr_pow(x, y); }

    double erf(double x) noexcept(noexcept(::erf(x))) {
        static std::map<double, double> values;
        auto [entry, inserted] = values.try_emplace(x);
        if (inserted) {
            using Exact = boost::multiprecision::cpp_dec_float_50;
            const auto value = boost::math::erf(Exact(x));
            entry->second = std::strtod(value.str(40, std::ios::scientific).c_str(), nullptr);
        }
        return entry->second;
    }
}
