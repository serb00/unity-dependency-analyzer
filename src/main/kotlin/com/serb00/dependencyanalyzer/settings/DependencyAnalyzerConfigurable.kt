package com.serb00.dependencyanalyzer.settings

import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.FormBuilder
import com.serb00.dependencyanalyzer.models.AnalysisType
import javax.swing.JComponent
import javax.swing.JPanel

/**
 * Settings UI panel for Unity Dependency Analyzer
 * Integrates with IntelliJ's standard settings framework
 */
class DependencyAnalyzerConfigurable : Configurable {
    
    private var mainPanel: JPanel? = null
    
    // UI Components - initialize lazily to avoid issues
    private lateinit var enableAutomatedChecksCheckBox: JBCheckBox
    private lateinit var runOnFileSaveCheckBox: JBCheckBox
    private lateinit var runOnGitCommitCheckBox: JBCheckBox
    
    private lateinit var onlyCircularDepsCheckBox: JBCheckBox
    
    private lateinit var enableThrottlingCheckBox: JBCheckBox
    private lateinit var throttleDelayField: JBTextField
    
    private lateinit var excludeDirectoriesField: JBTextField
    
    private lateinit var showToastNotificationsCheckBox: JBCheckBox
    private lateinit var showStatusBarUpdatesCheckBox: JBCheckBox
    private lateinit var updateToolWindowCheckBox: JBCheckBox
    
    override fun getDisplayName(): String = "Unity Dependency Analyzer"
    
    override fun createComponent(): JComponent? {
        val logger = thisLogger()
        logger.info("Creating Unity Dependency Analyzer settings component")
        
        // Initialize components here instead of as class properties
        enableAutomatedChecksCheckBox = JBCheckBox("Enable automated dependency checks")
        runOnFileSaveCheckBox = JBCheckBox("Run analysis on file save")
        runOnGitCommitCheckBox = JBCheckBox("Run analysis on Git commit")
        
        onlyCircularDepsCheckBox = JBCheckBox("Only check for circular dependencies (faster)")
        
        enableThrottlingCheckBox = JBCheckBox("Enable throttling for frequent saves")
        throttleDelayField = JBTextField("1000", 10)
        
        excludeDirectoriesField = JBTextField("Packages,Library,Temp", 30)
        
        showToastNotificationsCheckBox = JBCheckBox("Show toast notifications")
        showStatusBarUpdatesCheckBox = JBCheckBox("Show status bar updates")
        updateToolWindowCheckBox = JBCheckBox("Update tool window automatically")
        
        logger.info("All UI components initialized")
        
        val settings = DependencyAnalyzerSettings.getInstance()
        logger.info("Settings instance retrieved: enableAutomatedChecks=${settings.enableAutomatedChecks}")
        
        // Load current settings
        enableAutomatedChecksCheckBox.isSelected = settings.enableAutomatedChecks
        runOnFileSaveCheckBox.isSelected = settings.runOnFileSave
        runOnGitCommitCheckBox.isSelected = settings.runOnGitCommit
        
        onlyCircularDepsCheckBox.isSelected = settings.onlyCheckCircularDependencies
        
        println("DEBUG: Automated checks will run ALL analysis types (NAMESPACE + CLASS)")
        
        enableThrottlingCheckBox.isSelected = settings.enableThrottling
        throttleDelayField.text = settings.throttleDelayMs.toString()
        
        excludeDirectoriesField.text = settings.excludeDirectories
        
        showToastNotificationsCheckBox.isSelected = settings.showToastNotifications
        showStatusBarUpdatesCheckBox.isSelected = settings.showStatusBarUpdates
        updateToolWindowCheckBox.isSelected = settings.updateToolWindowOnAutoAnalysis
        
        logger.info("All component values loaded from settings")
        
        // Enable/disable child components based on main toggle
        enableAutomatedChecksCheckBox.addActionListener { e ->
            val logger = thisLogger()
            logger.info("Main checkbox clicked, new state: ${enableAutomatedChecksCheckBox.isSelected}")
            updateChildComponentsState()
        }
        
        // Enable/disable throttling field based on throttling checkbox
        enableThrottlingCheckBox.addActionListener { e ->
            throttleDelayField.isEnabled = enableThrottlingCheckBox.isSelected && enableAutomatedChecksCheckBox.isSelected
        }
        
        // Set initial state after all listeners are configured
        updateChildComponentsState()
        
        mainPanel = FormBuilder.createFormBuilder()
            .addLabeledComponent(JBLabel("Automation:"), enableAutomatedChecksCheckBox)
            .addSeparator()
            
            .addLabeledComponent(JBLabel("Triggers:"), runOnFileSaveCheckBox)
            .addComponent(runOnGitCommitCheckBox)
            .addSeparator()
            
            .addLabeledComponent(JBLabel("Analysis:"), onlyCircularDepsCheckBox)
            .addSeparator()
            
            .addLabeledComponent(JBLabel("Performance:"), enableThrottlingCheckBox)
            .addLabeledComponent(JBLabel("Throttle delay (ms):"), throttleDelayField)
            .addSeparator()
            
            .addLabeledComponent(JBLabel("Exclude directories:"), excludeDirectoriesField)
            .addComponentFillVertically(JBLabel("(comma-separated list)"), 0)
            .addSeparator()
            
            .addLabeledComponent(JBLabel("Notifications:"), showToastNotificationsCheckBox)
            .addComponent(showStatusBarUpdatesCheckBox)
            .addComponent(updateToolWindowCheckBox)
            
            .addComponentFillVertically(JPanel(), 0)
            .panel
        
        return mainPanel
    }
    
    private fun updateChildComponentsState() {
        val logger = thisLogger()
        val enabled = enableAutomatedChecksCheckBox.isSelected
        
        logger.info("Updating child components state. Main toggle enabled: $enabled")
        logger.info("Main checkbox visible: ${enableAutomatedChecksCheckBox.isVisible}, enabled: ${enableAutomatedChecksCheckBox.isEnabled}")
        
        // Ensure main checkbox is always enabled and visible
        enableAutomatedChecksCheckBox.isEnabled = true
        enableAutomatedChecksCheckBox.isVisible = true
        
        runOnFileSaveCheckBox.isEnabled = enabled
        runOnGitCommitCheckBox.isEnabled = enabled
        onlyCircularDepsCheckBox.isEnabled = enabled
        enableThrottlingCheckBox.isEnabled = enabled
        throttleDelayField.isEnabled = enabled && enableThrottlingCheckBox.isSelected
        excludeDirectoriesField.isEnabled = enabled
        showToastNotificationsCheckBox.isEnabled = enabled
        showStatusBarUpdatesCheckBox.isEnabled = enabled
        updateToolWindowCheckBox.isEnabled = enabled
        
        logger.info("Child components state updated. runOnFileSave enabled: ${runOnFileSaveCheckBox.isEnabled}")
    }
    
    override fun isModified(): Boolean {
        val logger = thisLogger()
        val settings = DependencyAnalyzerSettings.getInstance()
        
        val isModified = enableAutomatedChecksCheckBox.isSelected != settings.enableAutomatedChecks ||
                runOnFileSaveCheckBox.isSelected != settings.runOnFileSave ||
                runOnGitCommitCheckBox.isSelected != settings.runOnGitCommit ||
                onlyCircularDepsCheckBox.isSelected != settings.onlyCheckCircularDependencies ||
                enableThrottlingCheckBox.isSelected != settings.enableThrottling ||
                throttleDelayField.text.toIntOrNull() != settings.throttleDelayMs ||
                excludeDirectoriesField.text != settings.excludeDirectories ||
                showToastNotificationsCheckBox.isSelected != settings.showToastNotifications ||
                showStatusBarUpdatesCheckBox.isSelected != settings.showStatusBarUpdates ||
                updateToolWindowCheckBox.isSelected != settings.updateToolWindowOnAutoAnalysis
        
        logger.info("isModified check: $isModified")
        logger.info("enableAutomatedChecks - UI: ${enableAutomatedChecksCheckBox.isSelected}, Settings: ${settings.enableAutomatedChecks}")
        
        return isModified
    }
    
    override fun apply() {
        val logger = thisLogger()
        val settings = DependencyAnalyzerSettings.getInstance()
        
        logger.info("Applying settings changes...")
        logger.info("enableAutomatedChecks before: ${settings.enableAutomatedChecks}, setting to: ${enableAutomatedChecksCheckBox.isSelected}")
        
        settings.enableAutomatedChecks = enableAutomatedChecksCheckBox.isSelected
        settings.runOnFileSave = runOnFileSaveCheckBox.isSelected
        settings.runOnGitCommit = runOnGitCommitCheckBox.isSelected
        
        settings.onlyCheckCircularDependencies = onlyCircularDepsCheckBox.isSelected
        
        println("DEBUG: Automated checks will run ALL analysis types")
        
        settings.enableThrottling = enableThrottlingCheckBox.isSelected
        settings.throttleDelayMs = throttleDelayField.text.toIntOrNull() ?: 1000
        
        settings.excludeDirectories = excludeDirectoriesField.text.trim()
        
        settings.showToastNotifications = showToastNotificationsCheckBox.isSelected
        settings.showStatusBarUpdates = showStatusBarUpdatesCheckBox.isSelected
        settings.updateToolWindowOnAutoAnalysis = updateToolWindowCheckBox.isSelected
        
        logger.info("Settings applied. enableAutomatedChecks after: ${settings.enableAutomatedChecks}")
    }
    
    override fun reset() {
        val settings = DependencyAnalyzerSettings.getInstance()
        
        // Reload values from settings instead of recreating component
        enableAutomatedChecksCheckBox.isSelected = settings.enableAutomatedChecks
        runOnFileSaveCheckBox.isSelected = settings.runOnFileSave
        runOnGitCommitCheckBox.isSelected = settings.runOnGitCommit
        
        onlyCircularDepsCheckBox.isSelected = settings.onlyCheckCircularDependencies
        
        enableThrottlingCheckBox.isSelected = settings.enableThrottling
        throttleDelayField.text = settings.throttleDelayMs.toString()
        
        excludeDirectoriesField.text = settings.excludeDirectories
        
        showToastNotificationsCheckBox.isSelected = settings.showToastNotifications
        showStatusBarUpdatesCheckBox.isSelected = settings.showStatusBarUpdates
        updateToolWindowCheckBox.isSelected = settings.updateToolWindowOnAutoAnalysis
        
        updateChildComponentsState()
    }
    
}