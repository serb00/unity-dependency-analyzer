package com.serb00.dependencyanalyzer.settings

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.util.xmlb.XmlSerializerUtil
import com.serb00.dependencyanalyzer.models.AnalysisType

/**
 * Settings state for Unity Dependency Analyzer
 * Persists user preferences for automated checks
 */
@State(
    name = "DependencyAnalyzerSettings",
    storages = [Storage("dependencyAnalyzer.xml")]
)
@Service(Service.Level.APP)
class DependencyAnalyzerSettings : PersistentStateComponent<DependencyAnalyzerSettings> {
    
    // Main automation toggle
    var enableAutomatedChecks: Boolean = false
    
    // Trigger settings
    var runOnFileSave: Boolean = true
    var runOnGitCommit: Boolean = false
    
    // Analysis configuration - automated checks now run ALL analysis types
    var onlyCheckCircularDependencies: Boolean = false
    
    // Performance settings
    var enableThrottling: Boolean = true
    var throttleDelayMs: Int = 1000
    var enableSmartCaching: Boolean = true
    
    // Exclude patterns (comma-separated)
    var excludeDirectories: String = "Packages,Library,Temp"
    
    // Notification settings
    var showToastNotifications: Boolean = true
    var showStatusBarUpdates: Boolean = true
    var updateToolWindowOnAutoAnalysis: Boolean = false
    
    override fun getState(): DependencyAnalyzerSettings = this
    
    override fun loadState(state: DependencyAnalyzerSettings) {
        XmlSerializerUtil.copyBean(state, this)
    }
    
    companion object {
        fun getInstance(): DependencyAnalyzerSettings {
            return ApplicationManager.getApplication().getService(DependencyAnalyzerSettings::class.java)
        }
    }
}