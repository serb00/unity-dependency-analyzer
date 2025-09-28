package com.serb00.dependencyanalyzer.toolWindow

import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.content.ContentFactory

/**
 * Factory for creating the dependency analyzer tool window
 */
class DependencyAnalyzerToolWindowFactory : ToolWindowFactory {
    
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val dependencyAnalyzerToolWindow = DependencyAnalyzerToolWindow(project)
        val content = ContentFactory.getInstance().createContent(
            dependencyAnalyzerToolWindow.getContent(),
            "",
            false
        )
        toolWindow.contentManager.addContent(content)
    }
}