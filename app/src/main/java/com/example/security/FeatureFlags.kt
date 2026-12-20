package com.example.security

import com.example.BuildConfig

data class FeatureFlagStatus(
    val key: String,
    val labelEs: String,
    val buildEnabled: Boolean,
    val effectiveEnabled: Boolean,
    val note: String = ""
)

/**
 * Compile-time feature flags enforced across UI and data/repository layers.
 * Sensitive or infrastructure-dependent modules default to `false` until backend/consent readiness.
 */
object FeatureFlags {
    val PARENT_PORTAL_ENABLED: Boolean = BuildConfig.PARENT_PORTAL_ENABLED
    val IZIPAY_LIVE_ENABLED: Boolean = BuildConfig.IZIPAY_LIVE_ENABLED
    val AI_VIDEO_ANALYSIS_ENABLED: Boolean = BuildConfig.AI_VIDEO_ANALYSIS_ENABLED
    val ANDROID_RECORDING_WIDGET_ENABLED: Boolean = BuildConfig.ANDROID_RECORDING_WIDGET_ENABLED
    val ADVANCED_RANKINGS_ENABLED: Boolean = BuildConfig.ADVANCED_RANKINGS_ENABLED
    const val PARENT_CONSENT_VERSION: String = "2026.1"

    fun isParentPortalEffectivelyEnabled(
        remoteSettingEnabled: Boolean,
        buildFlagOverride: Boolean = PARENT_PORTAL_ENABLED
    ): Boolean = buildFlagOverride && remoteSettingEnabled

    fun isIzipayLiveEffectivelyEnabled(
        backendEnabled: Boolean,
        buildFlagOverride: Boolean = IZIPAY_LIVE_ENABLED
    ): Boolean = buildFlagOverride && backendEnabled

    fun isAiVideoAnalysisEffectivelyEnabled(
        backendConfigured: Boolean,
        buildFlagOverride: Boolean = AI_VIDEO_ANALYSIS_ENABLED
    ): Boolean = buildFlagOverride && backendConfigured

    fun isAdvancedRankingsEffectivelyEnabled(
        remoteEnabled: Boolean = true,
        buildFlagOverride: Boolean = ADVANCED_RANKINGS_ENABLED
    ): Boolean = buildFlagOverride && remoteEnabled

    fun snapshot(
        remoteParentPortalEnabled: Boolean = false,
        backendCallablesEnabled: Boolean = CloudFunctionsConfig.ENABLE_BACKEND_CALLABLES,
        videoBackendConfigured: Boolean = false
    ): List<FeatureFlagStatus> = listOf(
        FeatureFlagStatus(
            key = "PARENT_PORTAL_ENABLED",
            labelEs = "Portal de padres y tutores",
            buildEnabled = PARENT_PORTAL_ENABLED,
            effectiveEnabled = isParentPortalEffectivelyEnabled(remoteParentPortalEnabled),
            note = "Requiere bandera de compilación + configuración remota + consentimiento"
        ),
        FeatureFlagStatus(
            key = "IZIPAY_LIVE_ENABLED",
            labelEs = "Pagos reales Izipay",
            buildEnabled = IZIPAY_LIVE_ENABLED,
            effectiveEnabled = isIzipayLiveEffectivelyEnabled(backendCallablesEnabled),
            note = "Requiere backend seguro (Cloud Functions / HMAC)"
        ),
        FeatureFlagStatus(
            key = "AI_VIDEO_ANALYSIS_ENABLED",
            labelEs = "Análisis de vídeo con IA",
            buildEnabled = AI_VIDEO_ANALYSIS_ENABLED,
            effectiveEnabled = isAiVideoAnalysisEffectivelyEnabled(videoBackendConfigured),
            note = "Requiere proveedor compatible y revisión docente obligatoria"
        ),
        FeatureFlagStatus(
            key = "ANDROID_RECORDING_WIDGET_ENABLED",
            labelEs = "Widget de grabación rápida",
            buildEnabled = ANDROID_RECORDING_WIDGET_ENABLED,
            effectiveEnabled = ANDROID_RECORDING_WIDGET_ENABLED,
            note = "Acceso directo local; nunca graba automáticamente"
        ),
        FeatureFlagStatus(
            key = "ADVANCED_RANKINGS_ENABLED",
            labelEs = "Rankings avanzados SPORTS TOPS",
            buildEnabled = ADVANCED_RANKINGS_ENABLED,
            effectiveEnabled = isAdvancedRankingsEffectivelyEnabled(),
            note = "Historial y comparativas avanzadas sin alteración automática por IA"
        )
    )
}
