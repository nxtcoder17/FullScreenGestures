package me.nxtcoder17.fsg.tile

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import android.widget.Toast
import me.nxtcoder17.fsg.R
import me.nxtcoder17.fsg.service.GestureModeControl

/**
 * Quick Settings tile for the whole gesture mode:
 *
 * - On: FSG accessibility service enabled + full-gesture navigation.
 * - Off: service disabled + 3-button navigation.
 *
 * Both directions need WRITE_SECURE_SETTINGS (granted once over adb). Without it the tile
 * shows a "Grant adb permission" hint instead of toggling.
 */
class GestureTileService : TileService() {

    private companion object {
        const val TAG = "GestureTileService"
    }

    override fun onStartListening() {
        super.onStartListening()
        applyIcon()
        renderTile()
    }

    override fun onTileAdded() {
        super.onTileAdded()
        applyIcon()
    }

    override fun onClick() {
        super.onClick()
        try {
            toggle()
        } catch (e: Exception) {
            Log.e(TAG, "Tile toggle failed", e)
            Toast.makeText(this, R.string.quick_tile_write_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun toggle() {
        val canWrite = GestureModeControl.canWriteSecureSettings(this)
        val currentlyEnabled = GestureModeControl.isEnabled(this)
        Log.d(TAG, "onClick: enabled=$currentlyEnabled canWrite=$canWrite")

        if (!canWrite) {
            showPermissionToast()
            renderTile()
            return
        }

        val target = !currentlyEnabled
        if (GestureModeControl.setEnabled(this, target)) {
            Log.d(TAG, "toggle requested: target=$target")
            applyState(active = target)
        } else {
            Log.w(TAG, "toggle failed")
            Toast.makeText(this, R.string.quick_tile_write_failed, Toast.LENGTH_SHORT).show()
            renderTile()
        }
    }

    private fun showPermissionToast() {
        Toast.makeText(
            this,
            getString(R.string.quick_tile_permission_toast, packageName),
            Toast.LENGTH_LONG
        ).show()
    }

    private fun applyIcon() {
        qsTile?.icon = Icon.createWithResource(this, R.drawable.ic_quick_tile_gesture)
    }

    private fun renderTile() {
        applyState(active = GestureModeControl.isEnabled(this))
    }

    private fun applyState(active: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (!GestureModeControl.canWriteSecureSettings(this)) {
                getString(R.string.quick_tile_permission_hint)
            } else {
                getString(
                    if (active) R.string.quick_tile_subtitle_on
                    else R.string.quick_tile_subtitle_off
                )
            }
        }
        tile.updateTile()
    }
}
