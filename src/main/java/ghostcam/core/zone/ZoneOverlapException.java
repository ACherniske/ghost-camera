package ghostcam.core.zone;

/** Thrown when a zone would overlap another zone in the same dimension. */
public class ZoneOverlapException extends Exception {
	public ZoneOverlapException(String zoneId, String otherZoneId) {
		super("zone " + zoneId + " overlaps zone " + otherZoneId);
	}
}
