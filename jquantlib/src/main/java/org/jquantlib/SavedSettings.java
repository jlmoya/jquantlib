package org.jquantlib;

import org.jquantlib.time.Date;

/**
 * Keeps the settings as they are now, to give them back when it is closed. An evaluation date that was not set is not set
 * afterwards either (v1.44.1 settings.cpp:64-86).
 */
public class SavedSettings implements AutoCloseable {

    private final Date evaluationDate_ = new Settings().evaluationDateAsSet();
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
