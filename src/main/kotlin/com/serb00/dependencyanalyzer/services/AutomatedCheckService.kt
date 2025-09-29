package com.serb00.dependencyanalyzer.services

import com.intellij.notification.Notification
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.components.Service
import com.intellij.openapi.diagnostic.thisLogger
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.StatusBar
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.openapi.wm.WindowManager
import com.serb00.dependencyanalyzer.models.AnalysisType
import com.serb00.dependencyanalyzer.models.DependencyGraph
import com.serb00.dependencyanalyzer.settings.DependencyAnalyzerSettings
import com.serb00.dependencyanalyzer.toolWindow.DependencyAnalyzerToolWindow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Service for automated dependency checks
 * Handles background analysis, caching, and notifications
 */
@Service(Service.Level.PROJECT)
class AutomatedCheckService(private val project: Project) {
    
    private val logger = thisLogger()
    private val lastAnalysisTime = AtomicLong(0)
    private val fileChangeCache = ConcurrentHashMap<String, Long>()
    private var lastAnalysisResult: DependencyGraph? = null
    
    companion object {
        private const val NOTIFICATION_GROUP_ID = "Unity Dependency Analyzer"
        
        fun getInstance(project: Project): AutomatedCheckService {
            return project.getService(AutomatedCheckService::class.java)
        }
    }
    
    /**
     * Trigger automated analysis based on current settings
     * Called by file save listeners and Git commit hooks
     */
    fun triggerAutomatedAnalysis(reason: String = "File change detected") {
        val settings = DependencyAnalyzerSettings.getInstance()
        
        if (!settings.enableAutomatedChecks) {
            logger.debug("Automated checks disabled, skipping analysis")
            return
        }
        
        // Apply throttling if enabled
        if (settings.enableThrottling) {
            val currentTime = System.currentTimeMillis()
            val timeSinceLastAnalysis = currentTime - lastAnalysisTime.get()
            
            if (timeSinceLastAnalysis < settings.throttleDelayMs) {
                logger.debug("Analysis throttled, last run was ${timeSinceLastAnalysis}ms ago")
                return
            }
        }
        
        // Check smart caching for unchanged files
        if (settings.enableSmartCaching && !hasRelevantChanges()) {
            logger.debug("No relevant file changes detected, using cached result")
            
            // Use cached result if available
            lastAnalysisResult?.let { cachedResult ->
                ApplicationManager.getApplication().invokeLater {
                    handleAnalysisResults(cachedResult, "$reason (cached)", settings)
                }
                return
            }
        }
        
        logger.info("Triggering automated analysis: $reason")
        
        // Run analysis in background
        ProgressManager.getInstance().run(object : Task.Backgroundable(project, "Analyzing Dependencies", true) {
            override fun run(indicator: ProgressIndicator) {
                runAutomatedAnalysis(indicator, reason)
            }
        })
    }
    
    /**
     * Run the actual dependency analysis in background
     */
    private fun runAutomatedAnalysis(indicator: ProgressIndicator, reason: String) {
        try {
            indicator.text = "Analyzing Unity dependencies..."
            indicator.isIndeterminate = false
            indicator.fraction = 0.0
            
            val settings = DependencyAnalyzerSettings.getInstance()
            val service = DependencyAnalyzerService.getInstance(project)
            
            indicator.fraction = 0.3
            
            // Simplified approach: always run all available analysis types for automated checks
            val allAnalysisTypes = AnalysisType.entries.toSet()
            println("DEBUG: Running automated analysis with all available types: $allAnalysisTypes")
            
            // Run all analysis types
            val results = ReadAction.compute<List<DependencyGraph>, Exception> {
                service.analyzeDependencies(allAnalysisTypes)
            }
            
            // For notifications, we'll process the first result (or create a combined result)
            val result = if (results.isNotEmpty()) results.first() else {
                // Fallback to single analysis if multi-analysis fails
                ReadAction.compute<DependencyGraph, Exception> {
                    service.analyzeDependencies(AnalysisType.CLASS) // Default fallback
                }
            }
            
            println("DEBUG: Completed automated analysis for all types. Results count: ${results.size}")
            if (results.isNotEmpty()) {
                results.forEachIndexed { index, graph ->
                    println("DEBUG: Result $index (${graph.analysisType}): ${graph.nodes.size} nodes, ${graph.circularDependencies.size} circular deps")
                }
            }
            
            indicator.fraction = 0.8
            
            // Cache the result and clear change tracking
            lastAnalysisResult = result
            lastAnalysisTime.set(System.currentTimeMillis())
            
            // Clear file change cache since we just analyzed everything
            fileChangeCache.clear()
            
            indicator.fraction = 1.0
            
            // Handle results on EDT
            ApplicationManager.getApplication().invokeLater {
                handleAnalysisResults(result, reason, settings)
            }
            
        } catch (e: Exception) {
            logger.error("Automated analysis failed", e)
            
            ApplicationManager.getApplication().invokeLater {
                showErrorNotification("Automated dependency analysis failed: ${e.message}")
            }
        }
    }
    
    /**
     * Handle analysis results and show notifications
     */
    private fun handleAnalysisResults(result: DependencyGraph, reason: String, settings: DependencyAnalyzerSettings) {
        val circularCount = result.circularDependencies.size
        val nodeCount = result.nodes.size
        
        // Check if we only care about circular dependencies
        if (settings.onlyCheckCircularDependencies && circularCount == 0) {
            logger.debug("No circular dependencies found, skipping notifications")
            updateStatusBar("✅ No circular dependencies")
            return
        }
        
        // Show notifications based on settings
        if (settings.showToastNotifications) {
            showAnalysisNotification(nodeCount, circularCount, reason, result.analysisType)
        }
        
        if (settings.showStatusBarUpdates) {
            val statusMessage = if (circularCount > 0) {
                "⚠️ $circularCount circular dependencies found"
            } else {
                "✅ No circular dependencies"
            }
            updateStatusBar(statusMessage)
        }
        
        // Update tool window if enabled
        if (settings.updateToolWindowOnAutoAnalysis) {
            updateToolWindow(result)
        }
    }
    
    /**
     * Show toast notification with analysis results
     */
    private fun showAnalysisNotification(nodeCount: Int, circularCount: Int, reason: String, analysisType: AnalysisType) {
        val notificationGroup = NotificationGroupManager.getInstance()
            .getNotificationGroup(NOTIFICATION_GROUP_ID)
        
        val (title, content, type) = if (circularCount > 0) {
            Triple(
                "Circular Dependencies Detected",
                "Found $circularCount circular dependencies in $nodeCount nodes\nTriggered by: $reason",
                NotificationType.WARNING
            )
        } else {
            Triple(
                "Dependencies Analyzed",
                "No circular dependencies found in $nodeCount nodes\nTriggered by: $reason",
                NotificationType.INFORMATION
            )
        }
        
        val notification = notificationGroup.createNotification(title, content, type)
        
        // Add action to open tool window if circular dependencies found
        if (circularCount > 0) {
            notification.addAction(object : AnAction("View Details") {
                override fun actionPerformed(e: AnActionEvent) {
                    val toolWindow = ToolWindowManager.getInstance(project).getToolWindow("UnityDependencyAnalyzer")
                    if (toolWindow != null) {
                        toolWindow.activate(null)
                        // If tool window is not visible, show it
                        if (!toolWindow.isVisible) {
                            toolWindow.show()
                        }
                        
                        // Trigger the specific analysis that detected the circular dependencies
                        triggerAnalysisInToolWindow(analysisType)
                        
                    } else {
                        logger.error("UnityDependencyAnalyzer tool window not found")
                    }
                }
            })
        }
        
        notification.notify(project)
    }
    
    /**
     * Show error notification
     */
    private fun showErrorNotification(message: String) {
        val notificationGroup = NotificationGroupManager.getInstance()
            .getNotificationGroup(NOTIFICATION_GROUP_ID)
        
        val notification = notificationGroup.createNotification(
            "Dependency Analysis Error",
            message,
            NotificationType.ERROR
        )
        notification.notify(project)
    }
    
    /**
     * Update status bar with analysis results
     */
    private fun updateStatusBar(message: String) {
        val statusBar = WindowManager.getInstance().getStatusBar(project)
        statusBar?.info = "Unity Dependencies: $message"
    }
    
    /**
     * Update tool window with new analysis results
     */
    private fun updateToolWindow(result: DependencyGraph) {
        val toolWindow = ToolWindowManager.getInstance(project).getToolWindow("UnityDependencyAnalyzer")
        
        if (toolWindow?.isVisible == true) {
            // Get the tool window content and update it
            val contentManager = toolWindow.contentManager
            val content = contentManager.getContent(0)
            
            // For now, just log that we would update the tool window
            // In the future, this could call a method on DependencyAnalyzerToolWindow to refresh results
            if (content != null) {
                logger.debug("Tool window is visible, automated analysis results available for display")
                logger.debug("Found ${result.nodes.size} nodes and ${result.circularDependencies.size} circular dependencies")
            }
        }
    }
    
    /**
     * Check if there are relevant file changes since last analysis
     */
    private fun hasRelevantChanges(): Boolean {
        if (lastAnalysisTime.get() == 0L) {
            return true // No previous analysis
        }
        
        val lastAnalysis = lastAnalysisTime.get()
        return fileChangeCache.values.any { changeTime -> changeTime > lastAnalysis }
    }
    
    /**
     * Check if file should be analyzed based on exclude patterns
     */
    fun shouldAnalyzeFile(filePath: String): Boolean {
        val settings = DependencyAnalyzerSettings.getInstance()
        val excludePatterns = settings.excludeDirectories.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        
        return excludePatterns.none { pattern ->
            filePath.contains(pattern, ignoreCase = true)
        }
    }
    
    /**
     * Mark file as changed for cache invalidation
     */
    fun markFileChanged(filePath: String) {
        fileChangeCache[filePath] = System.currentTimeMillis()
    }
    
    /**
     * Get cached analysis result if available
     */
    fun getCachedResult(): DependencyGraph? = lastAnalysisResult
    
    /**
     * Clear analysis cache
     */
    fun clearCache() {
        fileChangeCache.clear()
        lastAnalysisResult = null
        lastAnalysisTime.set(0)
    }
    
    /**
     * Trigger analysis in the tool window when opened from notification
     */
    private fun triggerAnalysisInToolWindow(analysisType: AnalysisType) {
        try {
            val toolWindowManager = ToolWindowManager.getInstance(project)
            val toolWindow = toolWindowManager.getToolWindow("UnityDependencyAnalyzer")
            
            if (toolWindow != null) {
                val contentManager = toolWindow.contentManager
                val content = contentManager.selectedContent ?: contentManager.getContent(0)
                
                if (content != null) {
                    val toolWindowComponent = content.component
                    
                    // Find and click the appropriate button based on analysis type
                    val buttonToClick = when (analysisType) {
                        AnalysisType.NAMESPACE -> "C# Namespaces"
                        AnalysisType.CLASS -> "C# Classes"
                    }
                    
                    val button = findButtonByText(toolWindowComponent, buttonToClick)
                    
                    if (button != null) {
                        // Programmatically click the button to trigger analysis
                        button.doClick()
                    } else {
                        logger.warn("Could not find button with text '$buttonToClick' in tool window")
                    }
                    
                } else {
                    logger.warn("No content found in tool window")
                }
            } else {
                logger.error("Tool window 'UnityDependencyAnalyzer' not found")
            }
            
        } catch (e: Exception) {
            logger.error("Failed to trigger analysis in tool window", e)
        }
    }
    
    /**
     * Helper method to find a button by its text in the component hierarchy
     */
    private fun findButtonByText(component: java.awt.Component, buttonText: String): javax.swing.AbstractButton? {
        if (component is javax.swing.AbstractButton && component.text == buttonText) {
            return component
        }
        
        if (component is java.awt.Container) {
            for (child in component.components) {
                val button = findButtonByText(child, buttonText)
                if (button != null) return button
            }
        }
        
        return null
    }
    
    /**
     * Helper method to find all buttons in the component hierarchy (for debugging)
     */
    private fun findAllButtons(component: java.awt.Component): List<javax.swing.AbstractButton> {
        val buttons = mutableListOf<javax.swing.AbstractButton>()
        
        if (component is javax.swing.AbstractButton) {
            buttons.add(component)
        }
        
        if (component is java.awt.Container) {
            for (child in component.components) {
                buttons.addAll(findAllButtons(child))
            }
        }
        
        return buttons
    }
}