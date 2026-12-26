package org.jquantlib;

import org.jquantlib.time.Date;

/** Keeps the settings as they are now, to give them back when it is closed. */
public class SavedSettings implements AutoCloseable {

    private final Date evaluationDate_ = new Settings().evaluationDate();
    private final boolean includeReferenceDateEvents_ = new Settings().includeReferenceDateEvents();
    private final Boolean includeTodaysCashFlows_ = new Settings().includeTodaysCashFlows();
    private final boolean enforcesTodaysHistoricFixings_ = new Settings().isEnforcesTodaysHistoricFixings();

    @Override
    public void close() {
        final Settings settings = new Settings();
        settings.setEvaluationDate(evaluationDate_);
        settings.setIncludeReferenceDateEvents(includeReferenceDateEvents_);
        settings.setIncludeTodaysCashFlows(includeTodaysCashFlows_);
        settings.setEnforcesTodaysHistoricFixings(enforcesTodaysHistoricFixings_);
    }
}
