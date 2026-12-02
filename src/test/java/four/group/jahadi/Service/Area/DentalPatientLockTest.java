package four.group.jahadi.Service.Area;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.*;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;

class DentalPatientLockTest {

    @Test
    void samePatientWritesExcludeConcurrentThreadsWithinOneInstance()
        throws Exception {
        var area = new ObjectId();
        var patient = new ObjectId();
        var lock = DentalPatientLock.get(area, patient);
        var worker = Executors.newSingleThreadExecutor();
        lock.lock();
        try {
            var competing = worker.submit(() -> {
                var other = DentalPatientLock.get(
                    new ObjectId(area.toString()),
                    new ObjectId(patient.toString())
                );
                boolean acquired = other.tryLock(100, TimeUnit.MILLISECONDS);
                if (acquired) other.unlock();
                return acquired;
            });
            assertFalse(competing.get(2, TimeUnit.SECONDS));
        } finally {
            lock.unlock();
            worker.shutdownNow();
        }
    }
}
