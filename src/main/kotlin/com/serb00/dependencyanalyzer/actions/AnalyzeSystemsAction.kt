package com.serb00.dependencyanalyzer.actions

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.wm.ToolWindowManager

/**
 * Action to analyze ECS system dependencies
 */
class AnalyzeSystemsAction : AnAction() {
    
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.EDT
    
    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        
        // Show the tool window
        val toolWindow = ToolWindowManager.getInstance(project).getToolWindow("UnityDependencyAnalyzer")
        toolWindow?.show()
        
        // The tool window handles the actual analysis when its systems button is clicked
    }
    
    override fun update(e: AnActionEvent) {
        val project = e.project
        e.presentation.isEnabledAndVisible = project != null
    }
}