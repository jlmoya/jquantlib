// migration-harness/cpp/probes/methods/montecarlo/monte_carlo_messages_probe.cpp
// What the classes of ql/methods/montecarlo and ql/methods/lattices say when they refuse their arguments.

#include <ql/version.hpp>
#include <ql/discretizedasset.hpp>
#include <ql/math/matrix.hpp>
#include <ql/methods/lattices/bsmlattice.hpp>
#include <ql/methods/lattices/lattice1d.hpp>
#include <ql/methods/lattices/tflattice.hpp>
#include <ql/methods/montecarlo/brownianbridge.hpp>
#include <ql/methods/montecarlo/multipath.hpp>
#include <ql/methods/montecarlo/multipathgenerator.hpp>
#include <ql/methods/montecarlo/path.hpp>
#include <ql/methods/montecarlo/pathgenerator.hpp>
#include <ql/methods/montecarlo/sample.hpp>
#include <ql/processes/geometricbrownianprocess.hpp>
#include <ql/processes/stochasticprocessarray.hpp>
#include <functional>
#include "../../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    ReferenceWriter out("methods/montecarlo/monte_carlo_messages", QL_VERSION, "monte_carlo_messages_probe");

    void refused(const std::string& name, const std::function<void()>& f) {
        try {
            f();
            out.addCase(name, json::object(), "no error");
        } catch (const std::exception& e) {
            out.addCase(name, json::object(), e.what());
        }
    }

    class Zeros {
      public:
        typedef Sample<std::vector<Real> > sample_type;
        explicit Zeros(Size dimension) : sample_(std::vector<Real>(dimension, 0.0), 1.0) {}
        const sample_type& nextSequence() const { return sample_; }
        const sample_type& lastSequence() const { return sample_; }
        Size dimension() const { return sample_.value.size(); }

      private:
        sample_type sample_;
    };

    ext::shared_ptr<StochasticProcess1D> process() {
        return ext::make_shared<GeometricBrownianMotionProcess>(100.0, 0.05, 0.2);
    }

    ext::shared_ptr<StochasticProcess> two() {
        Matrix correlation(2, 2, 0.0);
        correlation[0][0] = correlation[1][1] = 1.0;
        return ext::make_shared<StochasticProcessArray>(
            std::vector<ext::shared_ptr<StochasticProcess1D> >{process(), process()}, correlation);
    }

    void paths() {
        refused("path, values", [] { Path(TimeGrid(1.0, 4), Array(3, 1.0)); });
        refused("path, at", [] { Path(TimeGrid(1.0, 4)).at(7); });
        refused("multipath, no asset", [] { MultiPath(0, TimeGrid(1.0, 4)); });
        refused("path generator, length", [] { PathGenerator<Zeros>(process(), 1.0, 4, Zeros(3), false); });
        refused("path generator, grid", [] { PathGenerator<Zeros>(process(), TimeGrid(1.0, 4), Zeros(5), false); });
        refused("multipath generator, dimension",
                [] { MultiPathGenerator<Zeros>(two(), TimeGrid(1.0, 4), Zeros(4), false); });
        refused("multipath generator, no times", [] {
            const std::vector<Time> start(1, 0.0);
            MultiPathGenerator<Zeros>(two(), TimeGrid(start.begin(), start.end()), Zeros(0), false);
        });
        refused("multipath generator, bridge",
                [] { MultiPathGenerator<Zeros>(two(), TimeGrid(1.0, 4), Zeros(8), true).next(); });
        refused("bridge, size", [] {
            std::vector<Real> in(3, 1.0), result(4);
            BrownianBridge(4).transform(in.begin(), in.end(), result.begin());
        });
        refused("bridge, empty", [] {
            std::vector<Real> in, result(4);
            BrownianBridge(4).transform(in.begin(), in.end(), result.begin());
        });

        // paths hold values of their own
        Array values(3, 1.0);
        Path path(TimeGrid(1.0, 2), values);
        values[1] = 5.0;
        MultiPath multi(std::vector<Path>{path, path});
        path[2] = 7.0;
        multi[0][0] = 3.0;
        out.addCase("path, copies", json::object(),
                    json{path[1], path[2], multi[0][0], multi[0][2], multi[1][0], multi[1][2]});
    }

    class NoBranches : public TreeLattice<NoBranches> {
      public:
        NoBranches() : TreeLattice<NoBranches>(TimeGrid(1.0, 2), 0) {}
        Array grid(Time) const override { return Array(); }
        Size size(Size) const { return 1; }
        Real discount(Size, Size) const { return 1.0; }
        Real probability(Size, Size, Size) const { return 1.0; }
        Size descendant(Size, Size, Size) const { return 0; }
    };

    struct FixedTree {
        explicit FixedTree(Real up) : up(up) {}
        Size size(Size i) const { return i + 1; }
        Real underlying(Size, Size) const { return 1.0; }
        Size descendant(Size, Size index, Size branch) const { return index + branch; }
        Real probability(Size, Size, Size branch) const { return branch == 1 ? up : 1.0 - up; }
        Real up;
    };

    ext::shared_ptr<Lattice> withSpread(Real up) {
        return ext::make_shared<TsiveriotisFernandesLattice<FixedTree> >(ext::make_shared<FixedTree>(up), 0.05, 1.0, 4,
                                                                         0.01, 0.2, 0.0);
    }

    void backwards(const ext::shared_ptr<Lattice>& lattice) {
        DiscretizedDiscountBond bond;
        bond.initialize(lattice, 0.5);
        bond.partialRollback(0.75);
    }

    void lattices() {
        refused("lattice, no branches", [] { NoBranches(); });
        refused("lattice, roll forward", [] {
            backwards(ext::make_shared<BlackScholesLattice<FixedTree> >(ext::make_shared<FixedTree>(0.5), 0.05, 1.0, 4));
        });
        refused("spread lattice, above one", [] { withSpread(1.25); });
        refused("spread lattice, negative", [] { withSpread(-0.25); });
        refused("spread lattice, roll forward", [] { backwards(withSpread(0.5)); });
    }
}

int main() {
    paths();
    lattices();
    out.write();
    return 0;
}
