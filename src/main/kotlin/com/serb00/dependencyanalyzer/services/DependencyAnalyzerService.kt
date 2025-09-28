package com.serb00.dependencyanalyzer.services

import com.intellij.openapi.components.Service
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiManager
import com.intellij.psi.search.FileTypeIndex
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.PsiFile
import com.intellij.openapi.fileTypes.FileType
import com.intellij.openapi.fileTypes.FileTypeRegistry
import com.serb00.dependencyanalyzer.models.*
import com.serb00.dependencyanalyzer.utils.CircularDependencyDetector
import java.util.regex.Pattern
import kotlin.collections.component1
import kotlin.collections.component2

/**
 * Core service for analyzing Unity C# dependencies
 * Ports the analysis algorithms from Python analyze_dependencies.py
 */
@Service(Service.Level.PROJECT)
class DependencyAnalyzerService(private val project: Project) {
    
    private val psiManager = PsiManager.getInstance(project)
    
    /**
     * Analyze dependencies based on the specified type
     */
    fun analyzeDependencies(analysisType: AnalysisType): DependencyGraph {
        return when (analysisType) {
            AnalysisType.NAMESPACE -> analyzeNamespaceDependencies()
            AnalysisType.CLASS -> analyzeClassDependencies()
            AnalysisType.CLASS_FILTERED -> analyzeClassDependenciesFiltered()
            AnalysisType.SYSTEMS_ONLY -> analyzeSystemsDependencies()
        }
    }
    
    /**
     * Get all C# files in the project
     */
    private fun getAllCSharpFiles(): Collection<PsiFile> {
        val scope = GlobalSearchScope.projectScope(project)
        val fileTypeRegistry = FileTypeRegistry.getInstance()
        val csharpFileType = fileTypeRegistry.getFileTypeByExtension("cs")
        val virtualFiles = FileTypeIndex.getFiles(csharpFileType, scope)
        return virtualFiles.mapNotNull { psiManager.findFile(it) }
    }
    
    /**
     * Remove comments from C# code content
     */
    private fun removeComments(content: String): String {
        val result = StringBuilder()
        var i = 0
        var inSingleLineComment = false
        var inMultiLineComment = false
        var inString = false
        var inChar = false
        
        while (i < content.length) {
            val current = content[i]
            val next = if (i + 1 < content.length) content[i + 1] else '\u0000'
            
            when {
                // Handle string literals
                current == '"' && !inChar && !inSingleLineComment && !inMultiLineComment -> {
                    if (!inString || (i > 0 && content[i - 1] != '\\')) {
                        inString = !inString
                    }
                    result.append(current)
                }
                // Handle character literals
                current == '\'' && !inString && !inSingleLineComment && !inMultiLineComment -> {
                    if (!inChar || (i > 0 && content[i - 1] != '\\')) {
                        inChar = !inChar
                    }
                    result.append(current)
                }
                // Handle single-line comments
                current == '/' && next == '/' && !inString && !inChar && !inMultiLineComment -> {
                    inSingleLineComment = true
                    i++ // Skip the second '/'
                }
                // Handle multi-line comments start
                current == '/' && next == '*' && !inString && !inChar && !inSingleLineComment -> {
                    inMultiLineComment = true
                    i++ // Skip the '*'
                }
                // Handle multi-line comments end
                current == '*' && next == '/' && inMultiLineComment -> {
                    inMultiLineComment = false
                    i++ // Skip the '/'
                }
                // Handle newlines (end single-line comments)
                current == '\n' || current == '\r' -> {
                    inSingleLineComment = false
                    result.append(current)
                }
                // Add non-comment content
                !inSingleLineComment && !inMultiLineComment -> {
                    result.append(current)
                }
            }
            i++
        }
        
        return result.toString()
    }
    
    /**
     * Extract namespace from C# file content
     */
    private fun extractNamespace(content: String): String? {
        val cleanContent = removeComments(content)
        val namespacePattern = Pattern.compile("^namespace\\s+([\\w.]+)", Pattern.MULTILINE)
        val matcher = namespacePattern.matcher(cleanContent)
        return if (matcher.find()) matcher.group(1) else null
    }
    
    /**
     * Extract using statements from C# file content
     */
    private fun extractUsingStatements(content: String): List<Pair<String, Int>> {
        val cleanContent = removeComments(content)
        val usings = mutableListOf<Pair<String, Int>>()
        
        val lines = cleanContent.split('\n')
        lines.forEachIndexed { index, line ->
            val usingMatcher = Pattern.compile("^\\s*using\\s+([\\w.]+);").matcher(line.trim())
            if (usingMatcher.find()) {
                val namespace = usingMatcher.group(1)
                if (!namespace.startsWith("System") && 
                    !namespace.startsWith("Unity") && 
                    !namespace.startsWith("UnityEngine")) {
                    usings.add(Pair(namespace, index + 1))
                }
            }
        }
        
        return usings
    }
    
    /**
     * Analyze namespace-level dependencies
     * Ported from Python lines 134-173
     */
    private fun analyzeNamespaceDependencies(): DependencyGraph {
        val dependencies = mutableMapOf<String, List<String>>()
        val dependencyDetails = mutableMapOf<String, List<DependencyDetail>>()
        val namespaceUsings = mutableMapOf<String, MutableMap<String, MutableList<String>>>()
        
        // First pass: collect all using statements with file locations
        for (file in getAllCSharpFiles()) {
            val content = file.text
            val namespace = extractNamespace(content) ?: continue
            val virtualFile = file.virtualFile
            val relativePath = virtualFile?.path?.removePrefix(project.basePath + "/") ?: virtualFile?.name ?: "unknown"
            
            val usings = extractUsingStatements(content)
            for ((targetNamespace, lineNum) in usings) {
                if (targetNamespace != namespace) {
                    namespaceUsings.getOrPut(namespace) { mutableMapOf() }
                        .getOrPut(targetNamespace) { mutableListOf() }
                        .add("$relativePath:$lineNum")
                }
            }
        }
        
        // Build dependencies and details
        for ((namespace, targets) in namespaceUsings) {
            if (targets.isNotEmpty()) {
                dependencies[namespace] = targets.keys.toList()
                dependencyDetails[namespace] = targets.map { (target, files) ->
                    DependencyDetail(target, files)
                }
            }
        }
        
        // Create nodes with details
        val circularDeps = CircularDependencyDetector.findCircularDependencies(dependencies)
        val circularNodes = CircularDependencyDetector.getCircularNodes(circularDeps)
        
        val nodes = dependencies.mapValues { (name, deps) ->
            DependencyNode(
                name = name.split('.').lastOrNull() ?: name,
                fullName = name,
                dependencies = deps,
                isCircular = name in circularNodes,
                details = dependencyDetails[name] ?: emptyList()
            )
        }
        
        return DependencyGraph(nodes, circularDeps, AnalysisType.NAMESPACE)
    }
    
    /**
     * Analyze class-level dependencies
     * Ported from Python lines 175-331
     */
    private fun analyzeClassDependencies(): DependencyGraph {
        val dependencies = mutableMapOf<String, List<String>>()
        val dependencyDetails = mutableMapOf<String, List<DependencyDetail>>()
        val allClasses = mutableMapOf<String, Pair<String, String>>() // class_name -> (namespace, full_name)
        
        // First pass: collect all classes
        for (file in getAllCSharpFiles()) {
            val content = file.text
            val cleanContent = removeComments(content)
            val namespace = extractNamespace(content) ?: "Global"
            
            // Extract class names using regex patterns
            val classPatterns = listOf(
                "(?:public|internal|private)?\\s*(?:static\\s+)?(?:partial\\s+)?(?:abstract\\s+)?class\\s+(\\w+)",
                "(?:public|internal|private)?\\s*(?:static\\s+)?(?:partial\\s+)?(?:sealed\\s+)?class\\s+(\\w+)",
                "(?:public|internal|private)?\\s*struct\\s+(\\w+)",
                "(?:public|internal|private)?\\s*(?:static\\s+)?(?:partial\\s+)?(?:abstract\\s+)?(?:sealed\\s+)?class\\s+(\\w+)"
            )
            
            val lines = cleanContent.split('\n')
            val nestedClasses = mutableSetOf<String>()
            
            // Find non-nested classes
            lines.forEachIndexed { i, line ->
                val stripped = line.trim()
                if (stripped.isEmpty() || stripped.startsWith("//")) return@forEachIndexed
                
                for (pattern in classPatterns) {
                    val matcher = Pattern.compile(pattern).matcher(stripped)
                    if (matcher.find()) {
                        val className = matcher.group(1)
                        
                        // Check if this appears to be nested
                        var isNested = false
                        for (j in (i - 1) downTo maxOf(0, i - 50)) {
                            val prevLine = lines[j].trim()
                            if (prevLine.isEmpty() || prevLine.startsWith("//")) continue
                            
                            if (Pattern.compile("\\b(?:class|struct)\\s+\\w+").matcher(prevLine).find()) {
                                // Count braces between previous class and current line
                                var braceBalance = 0
                                for (k in j until i) {
                                    val lineToCheck = lines[k]
                                    braceBalance += lineToCheck.count { it == '{' } - lineToCheck.count { it == '}' }
                                }
                                
                                if (braceBalance > 0) {
                                    isNested = true
                                    nestedClasses.add(className)
                                    break
                                } else {
                                    break
                                }
                            }
                        }
                        
                        // Only add non-nested classes
                        if (!isNested) {
                            val fullClassName = "$namespace.$className"
                            allClasses[className] = Pair(namespace, fullClassName)
                        }
                        break
                    }
                }
            }
        }
        
        // Second pass: find dependencies with detailed reasons
        for (file in getAllCSharpFiles()) {
            val content = file.text
            val cleanContent = removeComments(content)
            val namespace = extractNamespace(content) ?: "Global"
            val customUsings = extractUsingStatements(content).map { it.first }
            val relativePath = file.virtualFile?.path?.removePrefix(project.basePath + "/") ?: file.virtualFile?.name ?: "unknown"

            // Find all classes in this file
            val currentFileClasses = allClasses.filter { (className, pair) ->
                pair.first == namespace && Pattern.compile("(?:class|struct)\\s+${Pattern.quote(className)}").matcher(cleanContent).find()
            }
            
            // For each class in this file, find its dependencies
            for ((className, fullClassNamePair) in currentFileClasses) {
                val fullClassName = fullClassNamePair.second
                val classDeps = mutableListOf<String>()
                val classDepDetails = mutableMapOf<String, MutableList<String>>()
                
                val lines = cleanContent.split('\n')
                
                // Look for references to other classes
                for ((otherClassName, otherPair) in allClasses) {
                    val (otherNamespace, otherFullName) = otherPair
                    if (otherFullName == fullClassName) continue // Skip self-reference
                    
                    // Check namespace availability
                    if (otherNamespace != namespace &&
                        otherNamespace !in customUsings &&
                        otherNamespace != "Global") {
                        continue
                    }
                    
                    // Define patterns with descriptions
                    val classUsagePatterns = listOf(
                        ":\\s*${Pattern.quote(otherClassName)}" to "inheritance",
                        ":\\s*.*,\\s*${Pattern.quote(otherClassName)}" to "interface implementation",
                        "(?:public|private|protected|internal)\\s+${Pattern.quote(otherClassName)}\\s+\\w+" to "field declaration",
                        "<${Pattern.quote(otherClassName)}>" to "generic type parameter",
                        "RefRW<${Pattern.quote(otherClassName)}>" to "ECS component reference (RefRW)",
                        "RefRO<${Pattern.quote(otherClassName)}>" to "ECS component reference (RefRO)",
                        "SystemAPI\\..*<.*${Pattern.quote(otherClassName)}.*>" to "SystemAPI call",
                        "new\\s+${Pattern.quote(otherClassName)}\\s*[\\(\\{]" to "object instantiation",
                        "${Pattern.quote(otherClassName)}\\.\\w+" to "static member access",
                        "GetComponent<${Pattern.quote(otherClassName)}>" to "GetComponent call",
                        "HasComponent<${Pattern.quote(otherClassName)}>" to "HasComponent call",
                        "typeof\\(${Pattern.quote(otherClassName)}\\)" to "typeof reference",
                        "\\[UpdateBefore\\(typeof\\(${Pattern.quote(otherClassName)}\\)\\)\\]" to "UpdateBefore dependency",
                        "\\[UpdateAfter\\(typeof\\(${Pattern.quote(otherClassName)}\\)\\)\\]" to "UpdateAfter dependency",
                        "\\b${Pattern.quote(otherClassName)}\\b" to "general reference"
                    )
                    
                    var foundReferences = false
                    lines.forEachIndexed { lineNum, line ->
                        for ((pattern, description) in classUsagePatterns) {
                            if (Pattern.compile(pattern).matcher(line).find()) {
                                val reason = "$description ($relativePath:${lineNum + 1})"
                                classDepDetails.getOrPut(otherFullName) { mutableListOf() }.add(reason)
                                foundReferences = true
                                break
                            }
                        }
                    }
                    
                    if (foundReferences) {
                        classDeps.add(otherFullName)
                    }
                }
                
                if (classDeps.isNotEmpty()) {
                    dependencies[fullClassName] = classDeps.distinct()
                    dependencyDetails[fullClassName] = classDepDetails.map { (target, reasons) ->
                        DependencyDetail(target, reasons.distinct())
                    }
                }
            }
        }
        
        // Create nodes with details
        val circularDeps = CircularDependencyDetector.findCircularDependencies(dependencies)
        val circularNodes = CircularDependencyDetector.getCircularNodes(circularDeps)
        
        val nodes = dependencies.mapValues { (name, deps) ->
            DependencyNode(
                name = name.split('.').lastOrNull() ?: name,
                fullName = name,
                dependencies = deps,
                isCircular = name in circularNodes,
                details = dependencyDetails[name] ?: emptyList()
            )
        }
        
        return DependencyGraph(nodes, circularDeps, AnalysisType.CLASS)
    }
    
    /**
     * Analyze class dependencies with ECS pattern filtering
     */
    private fun analyzeClassDependenciesFiltered(): DependencyGraph {
        val allDependencies = analyzeClassDependencies()
        return filterEcsPatterns(allDependencies)
    }
    
    /**
     * Analyze only System classes (business logic)
     * Ported from Python lines 388-497
     */
    private fun analyzeSystemsDependencies(): DependencyGraph {
        val dependencies = mutableMapOf<String, List<String>>()
        val dependencyDetails = mutableMapOf<String, List<DependencyDetail>>()
        val allSystems = mutableSetOf<String>()
        val systemClasses = mutableMapOf<String, Pair<String, String>>()
        
        // Find all System classes
        for (file in getAllCSharpFiles()) {
            val content = file.text
            val cleanContent = removeComments(content)
            val namespace = extractNamespace(content) ?: "Global"
            
            // Find System classes (classes ending with "System" or implementing ISystem)
            val systemPatterns = listOf(
                "(?:public|internal|private)?\\s*(?:partial\\s+)?(?:struct|class)\\s+(\\w*System\\w*)(?:\\s*:|\\s+implements|\\s*\\{)",
                "(?:public|internal|private)?\\s*(?:partial\\s+)?(?:struct|class)\\s+(\\w+)\\s*:\\s*.*ISystem",
                "(?:public|internal|private)?\\s*(?:partial\\s+)?struct\\s+(\\w+)\\s*:\\s*.*ISystem"
            )
            
            for (pattern in systemPatterns) {
                val matcher = Pattern.compile(pattern).matcher(cleanContent)
                while (matcher.find()) {
                    val className = matcher.group(1)
                    if (className != null && !className.endsWith("Authoring") && 
                        !className.endsWith("Baker") && !className.endsWith("Data")) {
                        val fullName = "$namespace.$className"
                        systemClasses[className] = Pair(namespace, fullName)
                        allSystems.add(fullName)
                    }
                }
            }
        }
        
        // Find dependencies between systems with detailed reasons
        for (file in getAllCSharpFiles()) {
            val content = file.text
            val cleanContent = removeComments(content)
            val namespace = extractNamespace(content) ?: "Global"
            val customUsings = extractUsingStatements(content).map { it.first }
            val relativePath = file.virtualFile?.path?.removePrefix(project.basePath + "/") ?: file.virtualFile?.name ?: "unknown"
            
            // Check if this file contains any system classes
            val currentSystems = systemClasses.filter { (systemName, pair) ->
                pair.first == namespace && Pattern.compile("(?:struct|class)\\s+${Pattern.quote(systemName)}").matcher(cleanContent).find()
            }
            
            // For each system in this file, find dependencies on other systems
            for ((systemName, systemPair) in currentSystems) {
                val fullSystemName = systemPair.second
                val systemDeps = mutableListOf<String>()
                val systemDepDetails = mutableMapOf<String, MutableList<String>>()
                
                val lines = cleanContent.split('\n')
                
                for ((otherSystemName, otherPair) in systemClasses) {
                    val (otherNamespace, otherFullName) = otherPair
                    if (otherFullName == fullSystemName) continue
                    
                    // Check namespace availability
                    if (otherNamespace != namespace && 
                        otherNamespace !in customUsings && 
                        otherNamespace != "Global") {
                        continue
                    }
                    
                    // Define patterns with descriptions for system dependencies
                    val systemUsagePatterns = listOf(
                        "\\[UpdateBefore\\(typeof\\(${Pattern.quote(otherSystemName)}\\)\\)\\]" to "UpdateBefore dependency",
                        "\\[UpdateAfter\\(typeof\\(${Pattern.quote(otherSystemName)}\\)\\)\\]" to "UpdateAfter dependency",
                        "UpdateBefore.*${Pattern.quote(otherSystemName)}" to "UpdateBefore dependency",
                        "UpdateAfter.*${Pattern.quote(otherSystemName)}" to "UpdateAfter dependency",
                        "SystemAPI\\.GetSingleton<${Pattern.quote(otherSystemName)}>" to "SystemAPI singleton access",
                        "World\\.GetOrCreateSystem<${Pattern.quote(otherSystemName)}>" to "system reference",
                        "typeof\\(${Pattern.quote(otherSystemName)}\\)" to "typeof reference",
                        "\\b${Pattern.quote(otherSystemName)}\\b.*\\s+\\w+\\s*[;=]" to "variable/field reference",
                        "\\b${Pattern.quote(otherSystemName)}\\b" to "general reference"
                    )
                    
                    var foundReferences = false
                    lines.forEachIndexed { lineNum, line ->
                        for ((pattern, description) in systemUsagePatterns) {
                            if (Pattern.compile(pattern).matcher(line).find()) {
                                val reason = "$description ($relativePath:${lineNum + 1})"
                                systemDepDetails.getOrPut(otherFullName) { mutableListOf() }.add(reason)
                                foundReferences = true
                                break
                            }
                        }
                    }
                    
                    if (foundReferences) {
                        systemDeps.add(otherFullName)
                    }
                }
                
                // Always add the system to dependencies, even if it has no deps
                dependencies[fullSystemName] = systemDeps.distinct()
                if (systemDeps.isNotEmpty()) {
                    dependencyDetails[fullSystemName] = systemDepDetails.map { (target, reasons) ->
                        DependencyDetail(target, reasons.distinct())
                    }
                }
            }
        }
        
        // Add any remaining systems that weren't processed (standalone systems)
        for (system in allSystems) {
            if (system !in dependencies) {
                dependencies[system] = emptyList()
            }
        }
        
        // Create nodes with details
        val circularDeps = CircularDependencyDetector.findCircularDependencies(dependencies)
        val circularNodes = CircularDependencyDetector.getCircularNodes(circularDeps)
        
        val nodes = dependencies.mapValues { (name, deps) ->
            DependencyNode(
                name = name.split('.').lastOrNull() ?: name,
                fullName = name,
                dependencies = deps,
                isCircular = name in circularNodes,
                details = dependencyDetails[name] ?: emptyList()
            )
        }
        
        return DependencyGraph(nodes, circularDeps, AnalysisType.SYSTEMS_ONLY)
    }
    
    /**
     * Filter out natural ECS Authoring-Baker-ComponentData-System-Job circular dependencies
     * Ported from Python lines 499-590
     */
    private fun filterEcsPatterns(originalGraph: DependencyGraph): DependencyGraph {
        val dependencies = originalGraph.nodes.mapValues { (_, node) -> node.dependencies }
        val originalDetails = originalGraph.nodes.mapValues { (_, node) -> node.details }
        
        val filteredDeps = mutableMapOf<String, List<String>>()
        val filteredDetails = mutableMapOf<String, List<DependencyDetail>>()
        val ecsPatternEdges = mutableSetOf<Pair<String, String>>()
        
        // Identify ECS pattern groups (Authoring, Baker, ComponentData, System, Job, Event)
        val ecsGroups = mutableMapOf<String, MutableMap<String, String>>()
        
        for (className in dependencies.keys) {
            val shortName = className.split('.').lastOrNull() ?: className
            var baseName: String? = null
            var classType: String? = null
            
            when {
                shortName.endsWith("Authoring") -> {
                    baseName = shortName.dropLast(9) // Remove 'Authoring'
                    classType = "authoring"
                }
                shortName.endsWith("AuthoringBaker") -> {
                    baseName = shortName.dropLast(14) // Remove 'AuthoringBaker'
                    classType = "baker"
                }
                shortName.endsWith("Baker") -> {
                    baseName = shortName.dropLast(5) // Remove 'Baker'
                    classType = "baker"
                }
                shortName.endsWith("System") -> {
                    baseName = shortName.dropLast(6) // Remove 'System'
                    classType = "system"
                }
                shortName.endsWith("Job") -> {
                    baseName = shortName.dropLast(3) // Remove 'Job'
                    classType = "job"
                }
                shortName.endsWith("Event") -> {
                    baseName = shortName.dropLast(5) // Remove 'Event'
                    classType = "event"
                }
                !shortName.endsWith("Manager") && !shortName.endsWith("UI") -> {
                    // Likely a ComponentData struct
                    baseName = shortName
                    classType = "component"
                }
            }
            
            if (baseName != null && classType != null) {
                ecsGroups.getOrPut(baseName) { mutableMapOf() }[classType] = className
            }
        }
        
        // Mark ECS pattern edges (any relationship within the same ECS group)
        for ((baseName, group) in ecsGroups) {
            if (group.size >= 2) { // Has at least 2 components of the ECS pattern
                val groupClasses = group.values.toList()
                for (class1 in groupClasses) {
                    for (class2 in groupClasses) {
                        if (class1 != class2) {
                            ecsPatternEdges.add(Pair(class1, class2))
                        }
                    }
                }
            }
        }
        
        // Additional pattern: Filter Job system patterns and System ↔ Component patterns
        for ((fromClass, toClasses) in dependencies) {
            for (toClass in toClasses) {
                val fromShort = fromClass.split('.').lastOrNull() ?: fromClass
                val toShort = toClass.split('.').lastOrNull() ?: toClass
                
                // Job ↔ Component pattern
                if ((fromShort.endsWith("Job") && !toShort.endsWith("System") && !toShort.endsWith("Job") && !toShort.endsWith("Event")) ||
                    (toShort.endsWith("Job") && !fromShort.endsWith("System") && !fromShort.endsWith("Job") && !fromShort.endsWith("Event"))) {
                    ecsPatternEdges.add(Pair(fromClass, toClass))
                }
                
                // Job ↔ System pattern
                if ((fromShort.endsWith("Job") && toShort.endsWith("System")) ||
                    (fromShort.endsWith("System") && toShort.endsWith("Job"))) {
                    ecsPatternEdges.add(Pair(fromClass, toClass))
                }
                
                // System ↔ Component pattern (Systems naturally reference Components they process)
                if ((fromShort.endsWith("System") && !toShort.endsWith("System") && !toShort.endsWith("Job") &&
                     !toShort.endsWith("Event") && !toShort.endsWith("Authoring") && !toShort.endsWith("Baker") &&
                     !toShort.endsWith("Manager") && !toShort.endsWith("UI")) ||
                    (toShort.endsWith("System") && !fromShort.endsWith("System") && !fromShort.endsWith("Job") &&
                     !fromShort.endsWith("Event") && !fromShort.endsWith("Authoring") && !fromShort.endsWith("Baker") &&
                     !fromShort.endsWith("Manager") && !fromShort.endsWith("UI"))) {
                    
                    // Check if they share the same base name (e.g., Health ↔ HealthCheckSystem)
                    val fromBase = fromShort.replace(Regex("(System|Job|Event|Authoring|Baker)$"), "")
                    val toBase = toShort.replace(Regex("(System|Job|Event|Authoring|Baker)$"), "")
                    
                    // Filter if they share a common base name or if one is a subset of the other
                    if (fromBase.contains(toBase, ignoreCase = true) || toBase.contains(fromBase, ignoreCase = true) ||
                        fromBase == toBase) {
                        ecsPatternEdges.add(Pair(fromClass, toClass))
                    }
                }
            }
        }
        
        // Filter dependencies and details
        for ((fromClass, toClasses) in dependencies) {
            val filteredToClasses = toClasses.filter { toClass ->
                Pair(fromClass, toClass) !in ecsPatternEdges
            }
            
            val filteredClassDetails = originalDetails[fromClass]?.filter { detail ->
                Pair(fromClass, detail.targetName) !in ecsPatternEdges
            } ?: emptyList()
            
            if (filteredToClasses.isNotEmpty()) {
                filteredDeps[fromClass] = filteredToClasses
                if (filteredClassDetails.isNotEmpty()) {
                    filteredDetails[fromClass] = filteredClassDetails
                }
            }
        }
        
        // Create filtered nodes
        val circularDeps = CircularDependencyDetector.findCircularDependencies(filteredDeps)
        val circularNodes = CircularDependencyDetector.getCircularNodes(circularDeps)
        
        val nodes = filteredDeps.mapValues { (name, deps) ->
            DependencyNode(
                name = name.split('.').lastOrNull() ?: name,
                fullName = name,
                dependencies = deps,
                isCircular = name in circularNodes,
                details = filteredDetails[name] ?: emptyList()
            )
        }
        
        return DependencyGraph(nodes, circularDeps, AnalysisType.CLASS_FILTERED)
    }
    
    companion object {
        fun getInstance(project: Project): DependencyAnalyzerService {
            return project.getService(DependencyAnalyzerService::class.java)
        }
    }
}