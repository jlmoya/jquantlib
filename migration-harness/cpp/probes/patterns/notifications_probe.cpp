// migration-harness/cpp/probes/patterns/notifications_probe.cpp
// Who is told, and how often, when a handle is linked to another object, when a lazy object is frozen and thawed, and
// when an observer registers twice or leaves while its update waits.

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

    // the first of a pair that is told makes the other one leave
    class Rival : public Counter {
      public:
        Rival* other = nullptr;
        ext::shared_ptr<Observable> observable;
        void update() override {
            Counter::update();
            other->unregisterWith(observable);
        }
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
    {
        const auto q = ext::make_shared<SimpleQuote>(1.0);
        Counter twice, once;
        json steps = json::array();
        const auto step = [&] { steps.push_back({twice.count, once.count}); };
        twice.registerWith(q);
        once.registerWith(q);
        twice.registerWith(q);
        q->setValue(2.0);
        step();
        twice.unregisterWith(q);
        q->setValue(3.0);
        step();
        twice.unregisterWith(q); // not there any more
        twice.registerWith(q);
        q->setValue(4.0);
        step();
        out.addCase("registeredTwice", json::object(), steps);
    }
    {
        const auto q = ext::make_shared<SimpleQuote>(1.0);
        Counter leaves, stays;
        leaves.registerWith(q);
        stays.registerWith(q);
        ObservableSettings::instance().disableUpdates(true);
        q->setValue(2.0);
        leaves.unregisterWith(q);
        ObservableSettings::instance().enableUpdates();
        out.addCase("leavesWhileDeferred", json::object(), json{leaves.count, stays.count});
    }
    for (const bool deferred : {false, true}) {
        const auto q = ext::make_shared<SimpleQuote>(1.0);
        Rival a, b;
        a.other = &b;
        b.other = &a;
        a.observable = b.observable = q;
        a.registerWith(q);
        b.registerWith(q);
        if (deferred)
            ObservableSettings::instance().disableUpdates(true);
        q->setValue(2.0);
        ObservableSettings::instance().enableUpdates();
        out.addCase(deferred ? "leavesDuringDeferredUpdates" : "leavesDuringUpdates", json::object(),
                    a.count + b.count);
    }
    out.write();
}
