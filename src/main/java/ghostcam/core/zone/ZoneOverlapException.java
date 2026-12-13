package ghostcam.core.zone;

/** Thrown when a zone would overlap another zone in the same dimension. */
public class ZoneOverlapException extends Exception {
	private final String otherZoneId;

	public ZoneOverlapException(String zoneId, String otherZoneId) {
		super("zone " + zoneId + " overlaps zone " + otherZoneId);
		this.otherZoneId = otherZoneId;
	}

	/** The zone that is already there. */
	public String otherZoneId() {
		return otherZoneId;
	}
}
