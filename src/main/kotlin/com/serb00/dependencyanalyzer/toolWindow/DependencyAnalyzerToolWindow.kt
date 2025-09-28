package com.serb00.dependencyanalyzer.toolWindow

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBPanel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.treeStructure.Tree
import com.serb00.dependencyanalyzer.models.DependencyGraph
import com.serb00.dependencyanalyzer.models.AnalysisType
import com.serb00.dependencyanalyzer.services.DependencyAnalyzerService
import com.serb00.dependencyanalyzer.utils.GraphvizExporter
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Component
import java.awt.Container
import javax.swing.*
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeCellRenderer
import javax.swing.tree.DefaultTreeModel
import javax.swing.tree.TreePath

/**
 * Tool window for displaying dependency analysis results
 */
class DependencyAnalyzerToolWindow(private val project: Project) {
    
    private val tree = Tree()
    private val rootPanel = JBPanel<JBPanel<*>>(BorderLayout())
    private var currentGraph: DependencyGraph? = null
    
    init {
        setupUI()
    }
    
    private fun setupUI() {
        // Create toolbar
        val toolbar = createToolbar()
        rootPanel.add(toolbar, BorderLayout.NORTH)
        
        // Setup tree
        tree.cellRenderer = DependencyTreeCellRenderer()
        tree.isRootVisible = false
        tree.showsRootHandles = true
        
        // Add tree to scroll pane
        val scrollPane = JBScrollPane(tree)
        rootPanel.add(scrollPane, BorderLayout.CENTER)
        
        // Create status panel
        val statusPanel = createStatusPanel()
        rootPanel.add(statusPanel, BorderLayout.SOUTH)
        
        // Initially show empty state
        showEmptyState()
    }
    
    private fun createToolbar(): JPanel {
        val toolbar = JPanel()
        toolbar.layout = BoxLayout(toolbar, BoxLayout.X_AXIS)
        
        // Analysis type buttons
        val namespaceBtn = JButton("Analyze Namespaces")
        namespaceBtn.addActionListener { analyzeAndDisplay(AnalysisType.NAMESPACE) }
        
        val classBtn = JButton("Analyze Classes")
        classBtn.addActionListener { analyzeAndDisplay(AnalysisType.CLASS) }
        
        val classFilteredBtn = JButton("Classes (Filtered)")
        classFilteredBtn.addActionListener { analyzeAndDisplay(AnalysisType.CLASS_FILTERED) }
        
        val systemsBtn = JButton("Analyze Systems")
        systemsBtn.addActionListener { analyzeAndDisplay(AnalysisType.SYSTEMS_ONLY) }
        
        // Export button
        val exportBtn = JButton("Export DOT")
        exportBtn.addActionListener { exportCurrentGraph() }
        exportBtn.isEnabled = false
        
        toolbar.add(namespaceBtn)
        toolbar.add(Box.createHorizontalStrut(5))
        toolbar.add(classBtn)
        toolbar.add(Box.createHorizontalStrut(5))
        toolbar.add(classFilteredBtn)
        toolbar.add(Box.createHorizontalStrut(5))
        toolbar.add(systemsBtn)
        toolbar.add(Box.createHorizontalGlue())
        toolbar.add(exportBtn)
        
        // Store export button reference for enabling/disabling
        toolbar.putClientProperty("exportBtn", exportBtn)
        
        return toolbar
    }
    
    private fun createStatusPanel(): JPanel {
        val statusPanel = JPanel(BorderLayout())
        val statusLabel = JLabel("Ready")
        statusPanel.add(statusLabel, BorderLayout.WEST)
        
        // Store status label reference
        statusPanel.putClientProperty("statusLabel", statusLabel)
        
        return statusPanel
    }
    
    private fun analyzeAndDisplay(analysisType: AnalysisType) {
        SwingUtilities.invokeLater {
            updateStatus("Analyzing ${analysisType.name.lowercase().replace('_', ' ')} dependencies...")
            
            ApplicationManager.getApplication().runReadAction {
                try {
                    val service = DependencyAnalyzerService.getInstance(project)
                    val graph = service.analyzeDependencies(analysisType)
                    currentGraph = graph
                    
                    SwingUtilities.invokeLater {
                        displayGraph(graph)
                        updateStatus("Analysis complete. Found ${graph.nodes.size} nodes, ${graph.circularDependencies.size} circular dependencies")
                        
                        // Enable export button
                        getExportButton()?.isEnabled = true
                    }
                    
                } catch (e: Exception) {
                    SwingUtilities.invokeLater {
                        updateStatus("Error during analysis: ${e.message}")
                        showError("Analysis failed: ${e.message}")
                    }
                }
            }
        }
    }
    
    private fun displayGraph(graph: DependencyGraph) {
        val root = DefaultMutableTreeNode("Dependencies")
        val model = DefaultTreeModel(root)
        
        if (graph.nodes.isEmpty()) {
            root.add(DefaultMutableTreeNode("No dependencies found"))
        } else {
            // Group nodes by circular/non-circular
            val circularNodes = graph.nodes.values.filter { it.isCircular }
            val normalNodes = graph.nodes.values.filter { !it.isCircular }
            
            if (circularNodes.isNotEmpty()) {
                val circularRoot = DefaultMutableTreeNode("🔴 Circular Dependencies (${circularNodes.size})")
                root.add(circularRoot)
                
                for (node in circularNodes.sortedBy { it.name }) {
                    val nodeTreeNode = DefaultMutableTreeNode(NodeData(node.name, node.fullName, true))
                    circularRoot.add(nodeTreeNode)
                    
                    // Add dependencies
                    for (dep in node.dependencies) {
                        val depNode = graph.nodes[dep]
                        val depName = depNode?.name ?: dep.split('.').lastOrNull() ?: dep
                        val depTreeNode = DefaultMutableTreeNode(NodeData(depName, dep, depNode?.isCircular ?: false))
                        nodeTreeNode.add(depTreeNode)
                    }
                    
                    // Add details if available
                    if (node.details.isNotEmpty()) {
                        val detailsRoot = DefaultMutableTreeNode("Details")
                        nodeTreeNode.add(detailsRoot)
                        
                        for (detail in node.details) {
                            val targetNode = graph.nodes[detail.targetName]
                            val targetDisplayName = targetNode?.name ?: detail.targetName.split('.').lastOrNull() ?: detail.targetName
                            val detailTreeNode = DefaultMutableTreeNode("→ $targetDisplayName")
                            detailsRoot.add(detailTreeNode)
                            
                            for (reason in detail.reasons.take(3)) { // Limit to 3 reasons for UI
                                detailTreeNode.add(DefaultMutableTreeNode("• $reason"))
                            }
                            
                            if (detail.reasons.size > 3) {
                                detailTreeNode.add(DefaultMutableTreeNode("• ... and ${detail.reasons.size - 3} more"))
                            }
                        }
                    }
                }
            }
            
            if (normalNodes.isNotEmpty()) {
                val normalRoot = DefaultMutableTreeNode("🟢 Normal Dependencies (${normalNodes.size})")
                root.add(normalRoot)
                
                for (node in normalNodes.sortedBy { it.name }) {
                    val nodeTreeNode = DefaultMutableTreeNode(NodeData(node.name, node.fullName, false))
                    normalRoot.add(nodeTreeNode)
                    
                    // Add dependencies
                    for (dep in node.dependencies) {
                        val depNode = graph.nodes[dep]
                        val depName = depNode?.name ?: dep.split('.').lastOrNull() ?: dep
                        val depTreeNode = DefaultMutableTreeNode(NodeData(depName, dep, depNode?.isCircular ?: false))
                        nodeTreeNode.add(depTreeNode)
                    }
                }
            }
        }
        
        tree.model = model
        
        // Expand circular dependencies by default
        if (root.childCount > 0) {
            val firstChild = root.getChildAt(0)
            if (firstChild.toString().contains("Circular")) {
                tree.expandPath(TreePath(arrayOf(root, firstChild)))
            }
        }
    }
    
    private fun exportCurrentGraph() {
        val graph = currentGraph ?: return
        
        if (GraphvizExporter.exportToClipboard(graph)) {
            updateStatus("DOT format copied to clipboard successfully!")
            showExportSuccessDialog()
        } else {
            updateStatus("Failed to copy DOT format to clipboard")
            showError("Failed to copy to clipboard")
        }
    }
    
    private fun showExportSuccessDialog() {
        val message = """
            <html>
            <body style='width: 350px'>
            <h3>✅ Export Successful!</h3>
            <p>DOT format has been copied to clipboard.</p>
            <p>Click the link below to open Graphviz Online and paste your graph:</p>
            <p><a href='https://dreampuf.github.io/GraphvizOnline/'>🌐 Open Graphviz Online</a></p>
            <p><small>Then press Ctrl+V (or Cmd+V) to paste and visualize your dependency graph!</small></p>
            </body>
            </html>
        """.trimIndent()
        
        // Create a clickable HTML message
        val label = JLabel(message)
        label.addMouseListener(object : java.awt.event.MouseAdapter() {
            override fun mouseClicked(e: java.awt.event.MouseEvent?) {
                if (e?.clickCount == 1) {
                    try {
                        java.awt.Desktop.getDesktop().browse(java.net.URI("https://dreampuf.github.io/GraphvizOnline/"))
                    } catch (ex: Exception) {
                        updateStatus("Failed to open browser. Please visit: https://dreampuf.github.io/GraphvizOnline/")
                    }
                }
            }
        })
        
        label.cursor = java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR)
        
        JOptionPane.showMessageDialog(
            rootPanel,
            label,
            "Export Successful",
            JOptionPane.INFORMATION_MESSAGE
        )
    }
    
    private fun showEmptyState() {
        val root = DefaultMutableTreeNode("Unity Dependency Analyzer")
        root.add(DefaultMutableTreeNode("Click a button above to start analysis"))
        tree.model = DefaultTreeModel(root)
        updateStatus("Ready - Select an analysis type to begin")
    }
    
    private fun showError(message: String) {
        JOptionPane.showMessageDialog(
            rootPanel,
            message,
            "Error",
            JOptionPane.ERROR_MESSAGE
        )
    }
    
    private fun updateStatus(message: String) {
        getStatusLabel()?.text = message
    }
    
    private fun getStatusLabel(): JLabel? {
        return findComponentByProperty(rootPanel, "statusLabel") as? JLabel
    }
    
    private fun getExportButton(): JButton? {
        return findComponentByProperty(rootPanel, "exportBtn") as? JButton
    }
    
    private fun findComponentByProperty(parent: Container, propertyName: String): Component? {
        if (parent is JComponent && parent.getClientProperty(propertyName) != null) {
            return parent.getClientProperty(propertyName) as? Component
        }
        
        for (component in parent.components) {
            if (component is JComponent && component.getClientProperty(propertyName) != null) {
                return component.getClientProperty(propertyName) as? Component
            }
            if (component is Container) {
                val found = findComponentByProperty(component, propertyName)
                if (found != null) return found
            }
        }
        return null
    }
    
    fun getContent(): JComponent = rootPanel
    
    /**
     * Data class for tree nodes
     */
    data class NodeData(
        val displayName: String,
        val fullName: String,
        val isCircular: Boolean
    ) {
        override fun toString(): String = displayName
    }
    
    /**
     * Custom tree cell renderer for dependency nodes
     */
    private class DependencyTreeCellRenderer : DefaultTreeCellRenderer() {
        override fun getTreeCellRendererComponent(
            tree: JTree,
            value: Any,
            sel: Boolean,
            expanded: Boolean,
            leaf: Boolean,
            row: Int,
            hasFocus: Boolean
        ): Component {
            super.getTreeCellRendererComponent(tree, value, sel, expanded, leaf, row, hasFocus)
            
            val node = value as DefaultMutableTreeNode
            val userObject = node.userObject
            
            // Reset font to original before applying changes to prevent accumulating font size changes
            font = tree.font
            
            when {
                userObject is NodeData && userObject.isCircular -> {
                    foreground = if (sel) JBColor.WHITE else JBColor.RED
                    icon = null
                }
                userObject is NodeData -> {
                    foreground = if (sel) JBColor.WHITE else JBColor.BLACK
                    icon = null
                }
                userObject.toString().startsWith("🔴") -> {
                    foreground = if (sel) JBColor.WHITE else JBColor.RED
                }
                userObject.toString().startsWith("🟢") -> {
                    foreground = if (sel) JBColor.WHITE else JBColor.BLUE
                }
                userObject.toString().startsWith("→") -> {
                    foreground = if (sel) JBColor.WHITE else JBColor.DARK_GRAY
                }
                userObject.toString().startsWith("•") -> {
                    foreground = if (sel) JBColor.WHITE else JBColor.GRAY
                    font = font.deriveFont(font.style, font.size - 1f)
                }
            }
            
            return this
        }
    }
}