package de.subhransu.openrouter.springai.internal;

import de.subhransu.openrouter.springai.errors.OpenRouterHttpFailure;
import de.subhransu.openrouter.springai.errors.OpenRouterTransportException;
import java.lang.reflect.UndeclaredThrowableException;
import java.time.Duration;
import org.jspecify.annotations.Nullable;
import org.springframework.core.retry.RetryException;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.core.retry.Retryable;
import org.springframework.util.backoff.BackOff;
import org.springframework.util.backoff.BackOffExecution;

/**
 * Internal retry invocation utilities.
 *
 * <p>
 * This class is not part of the supported public API and may change or be removed in any
 * release.
 *
 * @author Subhransu De
 */
public final class Retries {

	/**
	 * Maximum provider-directed delay honored by the blocking retry worker. Longer values
	 * fall back to the application's configured Spring Retry backoff so an untrusted
	 * response cannot park the worker indefinitely.
	 */
	private static final Duration MAX_PROVIDER_BACKOFF = Duration.ofMinutes(5);

	private Retries() {
	}

	/**
	 * Invoke a retryable operation while preserving the exception semantics of
	 * {@code RetryTemplate.invoke(Supplier)} without linking to that Spring Framework
	 * 7.0.3+ method.
	 */
	// RetryTemplate.invoke rethrows the original cause instead of its retry wrapper.
	@SuppressWarnings("PMD.PreserveStackTrace")
	public static <T> T invoke(RetryTemplate retryTemplate, Retryable<T> retryable) {
		long startedAtNanos = System.nanoTime();
		RetryAfterAwarePolicy policy = new RetryAfterAwarePolicy(retryTemplate.getRetryPolicy(), startedAtNanos);
		RetryTemplate effectiveTemplate = new RetryTemplate(policy);
		effectiveTemplate.setRetryListener(retryTemplate.getRetryListener());
		try {
			return effectiveTemplate.execute(() -> {
				policy.retryAfter = null;
				try {
					return retryable.execute();
				}
				catch (Throwable ex) {
					policy.retryAfter = retryAfter(ex);
					throw ex;
				}
			});
		}
		catch (RetryException ex) {
			Throwable cause = ex.getCause();
			if (cause instanceof RuntimeException runtimeException) {
				throw runtimeException;
			}
			if (cause instanceof Error error) {
				throw error;
			}
			throw new UndeclaredThrowableException(cause);
		}
	}

	private static @Nullable Duration retryAfter(Throwable throwable) {
		return throwable instanceof OpenRouterHttpFailure httpException ? httpException.getRetryDelay() : null;
	}

	/**
	 * Return the exception the application's retry policy decides on. A transport failure
	 * is shown as its original cause, the exception the policy saw before the library
	 * mapped transport failures, so every existing policy retries exactly as before.
	 */
	private static Throwable policyView(Throwable throwable) {
		if (throwable instanceof OpenRouterTransportException transport && transport.getCause() != null) {
			return transport.getCause();
		}
		return throwable;
	}

	/**
	 * Select the larger configured or provider delay using Spring Retry's non-negative
	 * {@code long} millisecond representation. A provider extension that cannot fit in
	 * the remaining retry timeout declines the retry without sleeping. Negative values,
	 * values above {@link #MAX_PROVIDER_BACKOFF}, and values that cannot be represented
	 * as milliseconds fall back to the configured delay instead of creating an extreme
	 * worker sleep.
	 */
	static long effectiveBackOffMillis(long configuredDelay, @Nullable Duration providerDelay,
			@Nullable Duration remainingTimeout) {
		if (providerDelay == null || providerDelay.isNegative() || providerDelay.compareTo(MAX_PROVIDER_BACKOFF) > 0) {
			return configuredDelay;
		}
		try {
			long effectiveDelay = Math.max(configuredDelay, providerDelay.toMillis());
			if (effectiveDelay > configuredDelay && remainingTimeout != null) {
				long remainingMillis = remainingTimeout.toMillis();
				if (remainingMillis <= 0 || effectiveDelay >= remainingMillis) {
					return BackOffExecution.STOP;
				}
			}
			return effectiveDelay;
		}
		catch (ArithmeticException ex) {
			return configuredDelay;
		}
	}

	private static final class RetryAfterAwarePolicy implements RetryPolicy {

		private final RetryPolicy delegate;

		private final long startedAtNanos;

		private volatile @Nullable Duration retryAfter;

		private RetryAfterAwarePolicy(RetryPolicy delegate, long startedAtNanos) {
			this.delegate = delegate;
			this.startedAtNanos = startedAtNanos;
		}

		@Override
		public boolean shouldRetry(Throwable throwable) {
			return this.delegate.shouldRetry(policyView(throwable));
		}

		@Override
		public Duration getTimeout() {
			return this.delegate.getTimeout();
		}

		@Override
		public BackOff getBackOff() {
			BackOff configured = this.delegate.getBackOff();
			return () -> {
				BackOffExecution execution = configured.start();
				return () -> {
					long configuredDelay = execution.nextBackOff();
					if (configuredDelay == BackOffExecution.STOP) {
						return BackOffExecution.STOP;
					}
					return effectiveBackOffMillis(configuredDelay, this.retryAfter, remainingTimeout());
				};
			};
		}

		private @Nullable Duration remainingTimeout() {
			Duration timeout = this.delegate.getTimeout();
			if (timeout == null || timeout.isZero() || timeout.isNegative()) {
				return null;
			}
			long elapsedNanos = Math.max(0, System.nanoTime() - this.startedAtNanos);
			Duration remaining = timeout.minusNanos(elapsedNanos);
			return remaining.isNegative() || remaining.isZero() ? Duration.ZERO : remaining;
		}

	}

}
