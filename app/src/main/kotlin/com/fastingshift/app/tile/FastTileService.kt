package com.fastingshift.app.tile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.fastingshift.app.R
import com.fastingshift.app.di.AppEntryPoint
import com.fastingshift.app.ui.MainActivity
import com.fastingshift.app.widget.WidgetStartMode
import com.fastingshift.data.db.DatabaseKeyProvider
import com.fastingshift.data.db.FastingDatabase
import com.fastingshift.domain.protocol.Presets
import com.fastingshift.domain.service.StartResult
import dagger.hilt.android.EntryPointAccessors
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Quick Settings tile: one tap ends the running fast, or starts the default plan when no app
 * screen is needed. Anything that needs the checklist, a clinician acknowledgement or screening
 * opens the app instead, using the same rules as the home-screen widget ([WidgetStartMode]).
 */
class FastTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val entryPoint get() = EntryPointAccessors.fromApplication(applicationContext, AppEntryPoint::class.java)

    override fun onStartListening() {
        super.onStartListening()
        scope.launch { draw() }
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun { scope.launch { toggle() } } else scope.launch { toggle() }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun mode(): WidgetStartMode? {
        if (FastingDatabase.keyStatus(applicationContext) == DatabaseKeyProvider.Status.LOST) return null
        val ep = entryPoint
        val screening = ep.screeningRepository().getLatest()
        val proto = ep.settingsRepository().current().defaultProtocolId?.let(Presets::byId) ?: Presets.W16_8
        return WidgetStartMode.decide(
            hasActiveFast = ep.fastRepository().getActive() != null,
            gate = screening?.gateResult,
            clinicianAcknowledged = screening?.clinicianAcknowledged ?: false,
            planned = Duration.ofHours(proto.fastHours.toLong()),
        )
    }

    private suspend fun toggle() {
        val ep = entryPoint
        when (mode()) {
            WidgetStartMode.END -> {
                val result = ep.fastService().endActive()
                // The Timer shows refeeding guidance for long fasts ended elsewhere (SR-5).
                if (result?.refeeding != null) ep.settingsRepository().setPendingRefeeding(result.fast.id)
                ep.reminderCoordinator().reschedule()
            }
            WidgetStartMode.START_IN_BACKGROUND -> {
                val proto = ep.settingsRepository().current().defaultProtocolId?.let(Presets::byId) ?: Presets.W16_8
                // The service re-checks every rule; if anything changed, open the app instead.
                if (ep.fastService().start(proto) is StartResult.Started) ep.reminderCoordinator().reschedule()
                else openApp()
            }
            else -> openApp()
        }
        draw()
    }

    private suspend fun draw() {
        val tile = qsTile ?: return
        val mode = mode()
        val ep = entryPoint
        tile.label = getString(R.string.tile_label)
        val active = if (mode == WidgetStartMode.END) ep.fastRepository().getActive() else null
        tile.state = if (active != null) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        val subtitle = when {
            active != null -> {
                val elapsed = Duration.between(active.startAt, ep.clock().instant()).coerceAtLeast(Duration.ZERO)
                getString(R.string.tile_elapsed, elapsed.toHours(), elapsed.toMinutes() % 60)
            }
            mode == WidgetStartMode.START_IN_BACKGROUND -> {
                val proto = ep.settingsRepository().current().defaultProtocolId?.let(Presets::byId) ?: Presets.W16_8
                getString(R.string.tile_start, proto.name)
            }
            else -> getString(R.string.tile_open_app)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = subtitle
        tile.contentDescription = getString(R.string.tile_description, subtitle)
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openApp() {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        /** Asks the system to redraw the tile after a fast starts, ends or is edited elsewhere. */
        fun requestRefresh(context: Context) {
            try {
                requestListeningState(context, ComponentName(context, FastTileService::class.java))
            } catch (_: RuntimeException) {
                // Not added to Quick Settings, or the system tile service is unavailable.
            }
        }
    }
}
