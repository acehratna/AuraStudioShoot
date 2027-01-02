package com.aura.studioshoot.studio

import android.content.Context
import androidx.annotation.Keep
import com.aura.studioshoot.core.GridMode
import com.aura.studioshoot.core.PictureStyle

@Keep
data class SavedDslrSettings(
    val dslrConfig: DslrUltraConfig = DslrUltraConfig(),
    val workflowMode: StudioWorkflowMode = StudioWorkflowMode.AUTO,
    val mfnrHdrMode: MfnrHdrMode = MfnrHdrMode.OFF,
    val pictureStyle: PictureStyle = PictureStyle.STANDARD,
    val gridMode: GridMode = GridMode.RULE_OF_THIRDS,
    val showHistogram: Boolean = false,
    val showLevel: Boolean = false,
    val showPeaking: Boolean = false,
    val showZebra: Boolean = false
)

@Keep
object CameraPrefs {
    private const val PREFS_NAME = "aura_dslr_prefs"

    private const val KEY_ULTRA_ENABLED = "ultra_enabled"
    private const val KEY_CHROMA_DENOISE = "chroma_denoise"
    private const val KEY_LOCAL_TONE = "local_tone"
    private const val KEY_MICRO_CONTRAST = "micro_contrast"
    private const val KEY_ANTI_HALO_SHARP = "anti_halo_sharp"
    private const val KEY_FRINGE_SUPP = "fringe_supp"
    private const val KEY_ASPECT_RATIO = "aspect_ratio"
    private const val KEY_WORKFLOW_MODE = "workflow_mode"
    private const val KEY_MFNR_HDR_MODE = "mfnr_hdr_mode"
    private const val KEY_PICTURE_STYLE = "picture_style"
    private const val KEY_GRID_MODE = "grid_mode"
    private const val KEY_SHOW_HIST = "show_hist"
    private const val KEY_SHOW_LEVEL = "show_level"
    private const val KEY_SHOW_PEAKING = "show_peaking"
    private const val KEY_SHOW_ZEBRA = "show_zebra"

    fun load(context: Context): SavedDslrSettings {
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val defaults = DslrUltraConfig()

        val ratioName = sp.getString(KEY_ASPECT_RATIO, defaults.aspectRatio.name)
        val ratio = AspectRatioMode.entries.firstOrNull { it.name == ratioName } ?: defaults.aspectRatio

        val wfName = sp.getString(KEY_WORKFLOW_MODE, StudioWorkflowMode.AUTO.name)
        val wf = StudioWorkflowMode.entries.firstOrNull { it.name == wfName } ?: StudioWorkflowMode.AUTO

        val mfnrName = sp.getString(KEY_MFNR_HDR_MODE, MfnrHdrMode.OFF.name)
        val mfnr = MfnrHdrMode.entries.firstOrNull { it.name == mfnrName } ?: MfnrHdrMode.OFF

        val styName = sp.getString(KEY_PICTURE_STYLE, PictureStyle.STANDARD.name)
        val sty = PictureStyle.entries.firstOrNull { it.name == styName } ?: PictureStyle.STANDARD

        val gridName = sp.getString(KEY_GRID_MODE, GridMode.RULE_OF_THIRDS.name)
        val grid = GridMode.entries.firstOrNull { it.name == gridName } ?: GridMode.RULE_OF_THIRDS

        return SavedDslrSettings(
            dslrConfig = DslrUltraConfig(
                enabled = sp.getBoolean(KEY_ULTRA_ENABLED, defaults.enabled),
                chromaDenoise = sp.getFloat(KEY_CHROMA_DENOISE, defaults.chromaDenoise),
                localToneBoost = sp.getFloat(KEY_LOCAL_TONE, defaults.localToneBoost),
                microContrast = sp.getFloat(KEY_MICRO_CONTRAST, defaults.microContrast),
                antiHaloSharpen = sp.getFloat(KEY_ANTI_HALO_SHARP, defaults.antiHaloSharpen),
                fringeSuppression = sp.getFloat(KEY_FRINGE_SUPP, defaults.fringeSuppression),
                aspectRatio = ratio
            ),
            workflowMode = wf,
            mfnrHdrMode = mfnr,
            pictureStyle = sty,
            gridMode = grid,
            showHistogram = sp.getBoolean(KEY_SHOW_HIST, false),
            showLevel = sp.getBoolean(KEY_SHOW_LEVEL, false),
            showPeaking = sp.getBoolean(KEY_SHOW_PEAKING, false),
            showZebra = sp.getBoolean(KEY_SHOW_ZEBRA, false)
        )
    }

    fun save(context: Context, settings: SavedDslrSettings) {
        val sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val d = settings.dslrConfig
        sp.edit()
            .putBoolean(KEY_ULTRA_ENABLED, d.enabled)
            .putFloat(KEY_CHROMA_DENOISE, d.chromaDenoise)
            .putFloat(KEY_LOCAL_TONE, d.localToneBoost)
            .putFloat(KEY_MICRO_CONTRAST, d.microContrast)
            .putFloat(KEY_ANTI_HALO_SHARP, d.antiHaloSharpen)
            .putFloat(KEY_FRINGE_SUPP, d.fringeSuppression)
            .putString(KEY_ASPECT_RATIO, d.aspectRatio.name)
            .putString(KEY_WORKFLOW_MODE, settings.workflowMode.name)
            .putString(KEY_MFNR_HDR_MODE, settings.mfnrHdrMode.name)
            .putString(KEY_PICTURE_STYLE, settings.pictureStyle.name)
            .putString(KEY_GRID_MODE, settings.gridMode.name)
            .putBoolean(KEY_SHOW_HIST, settings.showHistogram)
            .putBoolean(KEY_SHOW_LEVEL, settings.showLevel)
            .putBoolean(KEY_SHOW_PEAKING, settings.showPeaking)
            .putBoolean(KEY_SHOW_ZEBRA, settings.showZebra)
            .apply()
    }
}
