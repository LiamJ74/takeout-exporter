package com.liam.takeout.engine

import java.io.File
import java.nio.file.Files

fun listTgzParts(dir: File): List<File> =
    dir.listFiles { f -> f.isFile && f.name.endsWith(".tgz") }.orEmpty().sortedBy { it.name }

fun main(args: Array<String>) {
    if (args.size < 2) { println("Usage: <partsDir> <outDir>"); return }
    val tmp = Files.createTempDirectory("takeout-engine").toFile()
    try {
        val r = runPipeline(listTgzParts(File(args[0])), listOf(LocalDestination(File(args[1]))), Layout.YEAR, InMemorySentStore(), tmp)
        println("sent=${r.sent} canDeleteParts=${r.canDeleteParts}")
    } finally { tmp.deleteRecursively() }
}
