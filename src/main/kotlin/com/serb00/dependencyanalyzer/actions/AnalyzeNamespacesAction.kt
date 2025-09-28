package com.serb00.dependencyanalyzer.actions

import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindowManager
import com.serb00.dependencyanalyzer.models.AnalysisType
import com.serb00.dependencyanalyzer.services.DependencyAnalyzerService

/**
 * Action to analyze namespace-level dependencies
 */
class AnalyzeNamespacesAction : AnAction() {
    
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        
        // Show the tool window
        val toolWindow = ToolWindowManager.getInstance(project).getToolWindow("UnityDependencyAnalyzer")
        toolWindow?.show()
        
        // Trigger analysis through the tool window
        // The tool window handles the actual analysis when its namespace button is clicked
    }
    
    override fun update(e: AnActionEvent) {
        val project = e.project
        e.presentation.isEnabledAndVisible = project != null
    }
}