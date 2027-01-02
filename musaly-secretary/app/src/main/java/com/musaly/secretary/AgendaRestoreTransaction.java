package com.musaly.secretary;
import java.util.List;

/** Contract stub for test-led agenda-only transactional restore. No binding to Android storage. */
final class AgendaRestoreTransaction {
    enum WriteResult { COMMITTED, STALE, FAILED }
    enum Result { APPLIED, NO_CHANGE, STALE, REJECTED, FAILED_UNCHANGED, ROLLED_BACK, HOLD }
    static final class Snapshot {
        final String raw,canonical;
        Snapshot(String raw,String canonical){this.raw=raw;this.canonical=canonical;}
    }
    interface Store {
        Snapshot read();
        WriteResult compareAndWrite(Snapshot expected,Snapshot replacement);
    }
    static final class Preview {
        final int additions;
        private Preview(int additions){this.additions=additions;}
    }
    AgendaRestoreTransaction(Store store){}
    Preview preview(List<Draft> restored){return new Preview(0);}
    Result confirm(Preview preview){return Result.HOLD;}
    boolean isFrozen(){return true;}
}
