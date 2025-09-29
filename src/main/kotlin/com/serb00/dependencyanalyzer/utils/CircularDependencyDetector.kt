package com.serb00.dependencyanalyzer.utils

/**
 * Utility class for detecting circular dependencies using DFS algorithm
 * Ported from Python analyze_dependencies.py lines 25-132
 */
object CircularDependencyDetector {
    
    /**
     * Find circular dependencies using DFS
     * @param dependencies Map of node -> list of dependencies
     * @return Set of circular dependency edges
     */
    fun findCircularDependencies(dependencies: Map<String, List<String>>): Set<Pair<String, String>> {
        println("DEBUG CircularDependencyDetector: Starting analysis with ${dependencies.size} nodes")
        
        val circularDeps = mutableSetOf<Pair<String, String>>()
        val circularNodes = mutableSetOf<String>()
        val visited = mutableSetOf<String>()
        val recStack = mutableSetOf<String>()
        
        fun dfs(node: String, path: MutableList<String>): Boolean {
            if (node in recStack) {
                // Found a cycle - add all edges in the cycle
                println("DEBUG: Found cycle involving node '$node', path: $path")
                val cycleStart = path.indexOf(node)
                if (cycleStart >= 0) {
                    val cycle = path.subList(cycleStart, path.size) + node
                    println("DEBUG: Full cycle detected: $cycle")
                    for (i in 0 until cycle.size - 1) {
                        val edge = Pair(cycle[i], cycle[i + 1])
                        circularDeps.add(edge)
                        circularNodes.add(cycle[i])
                        circularNodes.add(cycle[i + 1])
                        println("DEBUG: Added circular edge: ${edge.first} -> ${edge.second}")
                    }
                } else {
                    // Node not in path, just add the direct edge
                    if (path.isNotEmpty()) {
                        val edge = Pair(path.last(), node)
                        circularDeps.add(edge)
                        circularNodes.add(path.last())
                        circularNodes.add(node)
                        println("DEBUG: Added direct circular edge: ${edge.first} -> ${edge.second}")
                    }
                }
                return true
            }
            
            if (node in visited) {
                return false
            }
            
            visited.add(node)
            recStack.add(node)
            
            for (neighbor in dependencies[node] ?: emptyList()) {
                val newPath = path.toMutableList()
                newPath.add(node)
                if (dfs(neighbor, newPath)) {
                    return true
                }
            }
            
            recStack.remove(node)
            return false
        }
        
        // Run DFS from each unvisited node
        for (node in dependencies.keys) {
            if (node !in visited) {
                dfs(node, mutableListOf())
            }
        }
        
        println("DEBUG: Found ${circularDeps.size} potential circular dependencies before filtering:")
        circularDeps.forEach { (from, to) ->
            println("DEBUG:   $from -> $to")
        }
        
        // Filter to only include truly circular edges
        val trulyCircular = circularDeps.filter { (from, to) ->
            val isCircular = isEdgeTrulyCircular(from, to, dependencies)
            println("DEBUG: Edge $from -> $to is truly circular: $isCircular")
            isCircular
        }.toSet()
        
        println("DEBUG: Final circular dependencies (${trulyCircular.size}):")
        trulyCircular.forEach { (from, to) ->
            println("DEBUG:   $from -> $to")
        }
        
        return trulyCircular
    }
    
    /**
     * Check if a specific edge is part of a circular path
     */
    private fun isEdgeTrulyCircular(fromNode: String, toNode: String, dependencies: Map<String, List<String>>): Boolean {
        val visitedForPath = mutableSetOf<String>()
        
        fun canReachBack(current: String, target: String): Boolean {
            if (current == target) {
                return true
            }
            if (current in visitedForPath) {
                return false
            }
            visitedForPath.add(current)
            
            for (neighbor in dependencies[current] ?: emptyList()) {
                if (canReachBack(neighbor, target)) {
                    return true
                }
            }
            return false
        }
        
        return canReachBack(toNode, fromNode)
    }
    
    /**
     * Get all nodes that are part of circular dependencies
     */
    fun getCircularNodes(circularDependencies: Set<Pair<String, String>>): Set<String> {
        val circularNodes = mutableSetOf<String>()
        for ((from, to) in circularDependencies) {
            circularNodes.add(from)
            circularNodes.add(to)
        }
        return circularNodes
    }
}