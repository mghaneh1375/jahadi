package four.group.jahadi.Security;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import io.github.bucket4j.*;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Bounded, process-local throttling. No database record per login attempt. */
@Component
public class PatientLoginRateLimiter {
  private final Cache<String, Bucket> buckets =
      CacheBuilder.newBuilder().maximumSize(10000).expireAfterAccess(30, TimeUnit.MINUTES).build();

  public void check(String identifier, String ip) {
    String key = four.group.jahadi.Service.PatientPortalService.hash(identifier + "|" + ip);
    try {
      Bucket bucket =
          buckets.get(
              key,
              () ->
                  Bucket.builder()
                      .addLimit(Bandwidth.classic(5, Refill.intervally(5, Duration.ofMinutes(15))))
                      .build());
      if (!bucket.tryConsume(1))
        throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "کمی بعد دوباره تلاش کنید");
    } catch (java.util.concurrent.ExecutionException e) {
      throw new IllegalStateException("Could not initialize login limiter", e);
    }
  }
}
