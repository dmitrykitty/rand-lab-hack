package pl.eppka.crm.session;

/**
 * Contents of a signed session cookie.
 *
 * @param login       account the session belongs to
 * @param fingerprint hash of role, scope and password hash at login time; any change of those ends the session
 * @param expiresAt   expiry as Unix epoch seconds
 */
public record SessionToken(String login, String fingerprint, long expiresAt) {
}
