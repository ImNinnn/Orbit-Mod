package dev.orbit.cosmetic.common.account;

/** Signing in failed; {@link #reason} says why, for a message the player understands. */
public final class AuthException extends Exception {
	public enum Reason {
		/** The Microsoft account has no Xbox profile yet (made at xbox.com). */
		NO_XBOX,
		/** A child account outside a family group. */
		CHILD,
		/** Xbox Live is not available in the account's country. */
		COUNTRY,
		/** The account needs to be verified (an adult account in South Korea). */
		VERIFY,
		/** The account does not own Minecraft: Java Edition (or Game Pass). */
		NOT_OWNED,
		/** The session ended or was revoked: sign in again. */
		EXPIRED,
		/** The player turned the sign-in down, or the code ran out. */
		DECLINED,
		/** Too many sign-ins: wait a little. */
		RATE_LIMITED,
		/** No answer (network). */
		NETWORK,
		OTHER
	}

	public final Reason reason;

	public AuthException(Reason reason, String message) {
		super(message);
		this.reason = reason;
	}
}
