#include <ql/version.hpp>
#include <ql/patterns/observable.hpp>
#include "../common.hpp"

using namespace QuantLib;
using namespace jqml_harness;

struct Counter : Observer {
    int calls = 0;
    void update() override { ++calls; }
};

int main() {
    ReferenceWriter out("patterns/observer_sources", QL_VERSION, "observer_sources_probe");
    auto a = ext::make_shared<Observable>(), b = ext::make_shared<Observable>();
    auto original = ext::make_shared<Counter>();
    Counter copy;
    original->registerWith(a);
    original->registerWith(b);
    copy.registerWithObservables(nullptr);
    copy.registerWithObservables(original);
    copy.registerWithObservables(original);
    a->notifyObservers();
    b->notifyObservers();
    out.addCase("after copy", json::object(), copy.calls);
    copy.unregisterWithAll();
    copy.unregisterWithAll();
    a->notifyObservers();
    b->notifyObservers();
    out.addCase("after removal", json::object(), copy.calls);
    out.addCase("original", json::object(), original->calls);
    copy.registerWithObservables(original);
    b->notifyObservers();
    out.addCase("resubscribed", json::object(), copy.calls);
    out.write();
}
