package ghostcam.client.body;

//? if <26.3 {
/*/^* Older versions send what the body does within its tick, which a held body does not have. ^/
public interface HeldBefore263 {
	void ghostcam$tickHeld();
}
*///?}
