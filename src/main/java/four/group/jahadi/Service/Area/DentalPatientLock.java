package four.group.jahadi.Service.Area;

/** Serializes screening and dental writes for a patient within this application instance. */
public final class DentalPatientLock {

    private static final java.util.concurrent.locks.ReentrantLock[] LOCKS =
        new java.util.concurrent.locks.ReentrantLock[64];

    static {
        for (int i = 0; i < LOCKS.length; i++) LOCKS[i] =
            new java.util.concurrent.locks.ReentrantLock();
    }

    public static java.util.concurrent.locks.ReentrantLock get(
        Object area,
        Object patient
    ) {
        return LOCKS[
            Math.floorMod(java.util.Objects.hash(area, patient), LOCKS.length)
        ];
    }

    private DentalPatientLock() {}
}
