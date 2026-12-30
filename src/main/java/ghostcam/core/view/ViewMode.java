package ghostcam.core.view;

/** WHOLE_ZONE: the client keeps every zone chunk. STREAMING: chunks follow the camera, plus prefetch around saved cameras. */
public enum ViewMode {
	WHOLE_ZONE,
	STREAMING
}
