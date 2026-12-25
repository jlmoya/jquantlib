// migration-harness/cpp/probes/patterns/notifications_probe.cpp
// Who is told, and how often, when a handle is linked to another object, and when a lazy object is frozen and thawed.

#include <ql/version.hpp>
#include <ql/handle.hpp>
#include <ql/patterns/lazyobject.hpp>
#include <ql/quotes/simplequote.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

namespace {
    class Counter : public Observer {
      public:
        int count = 0;
        void update() override { ++count; }
    };

    class Lazy : public LazyObject {
      public:
        mutable int calculations = 0;
        void performCalculations() const override { ++calculations; }
        void force() { calculate(); }
    };
}

int main() {
    ReferenceWriter out("patterns/notifications", QL_VERSION, "notifications_probe");
    {
        const auto q1 = ext::make_shared<SimpleQuote>(1.0), q2 = ext::make_shared<SimpleQuote>(2.0);
        RelinkableHandle<Quote> h(q1);
        Counter ofHandle, of1, of2;
        ofHandle.registerWith(h);
        of1.registerWith(q1);
        of2.registerWith(q2);
        json steps = json::array();
        const auto step = [&] { steps.push_back({ofHandle.count, of1.count, of2.count}); };
        h.linkTo(q2);
        step();
        h.linkTo(q2);
        step();
        q1->setValue(3.0);
        step();
        q2->setValue(3.0);
        step();
        h.linkTo(q1, false);
        step();
        q1->setValue(4.0);
        step();
        h.linkTo(q1, true);
        step();
        q1->setValue(5.0);
        step();
        h.linkTo(ext::shared_ptr<Quote>());
        step();
        h.linkTo(q2);
        step();
        h.reset();
        step();
        out.addCase("handle", json::object(), steps);
        bool error = false;
        try {
            h.currentLink();
        } catch (const std::exception&) {
            error = true;
        }
        out.addCase("emptyHandle", json::object(), error);
    }
    {
        const auto lazy = ext::make_shared<Lazy>();
        Counter counter;
        counter.registerWith(lazy);
        json steps = json::array();
        const auto step = [&] { steps.push_back({counter.count, lazy->calculations}); };
        lazy->force();
        step();
        lazy->unfreeze(); // not frozen
        step();
        lazy->freeze();
        lazy->update();
        step();
        lazy->force();
        step();
        lazy->unfreeze();
        step();
        lazy->unfreeze();
        step();
        lazy->force();
        step();
        lazy->freeze();
        lazy->recalculate();
        step();
        out.addCase("lazy", json::object(), steps);
    }
    out.write();
}
