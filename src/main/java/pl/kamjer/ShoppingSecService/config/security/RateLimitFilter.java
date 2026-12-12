package pl.kamjer.ShoppingSecService.config.security;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.Refill;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory rate limiter for the public token-validation endpoint (`GET /user`).
 *
 * <p>A token bucket (bucket4j) is kept per client IP. Requests beyond the limit get
 * HTTP 429 with a {@code Retry-After} header.</p>
 *
 * <p>Buckets are per instance. If the service is scaled behind a load balancer the
 * same rate limiting must also be enforced at the infrastructure layer (e.g. Nginx).</p>
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);

    private final boolean enabled;
    private final long limit;
    private final Duration period;
    private final UrlPathHelper urlPathHelper = new UrlPathHelper();
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    public RateLimitFilter(
            @Value("${security.rate-limiter.enabled:true}") boolean enabled,
            @Value("${security.rate-limiter.limit:30}") long limit,
            @Value("${security.rate-limiter.period-minutes:1}") long periodMinutes) {
        this.enabled = enabled;
        this.limit = limit;
        this.period = Duration.ofMinutes(periodMinutes);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!enabled) {
            return true;
        }
        return !HttpMethod.GET.matches(request.getMethod())
                || !"/user".equals(urlPathHelper.getPathWithinApplication(request));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String clientIp = request.getRemoteAddr();
        Bucket bucket = buckets.computeIfAbsent(clientIp, this::newBucket);
        if (bucket.tryConsume(1)) {
            filterChain.doFilter(request, response);
            return;
        }
        long retryAfterSeconds = retryAfterSeconds();
        log.warn("Rate limit exceeded for {} on GET /user", clientIp);
        response.setStatus(429);
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write("Too many requests. Retry after " + retryAfterSeconds + " seconds.");
    }

    private Bucket newBucket(String clientIp) {
        return Bucket.builder()
                .addLimit(Bandwidth.classic(limit, Refill.greedy(limit, period)))
                .build();
    }

    private long retryAfterSeconds() {
        double secondsForOneToken = Math.ceil(period.toSeconds() / (double) limit);
        return Math.max(1, (long) secondsForOneToken);
    }
}