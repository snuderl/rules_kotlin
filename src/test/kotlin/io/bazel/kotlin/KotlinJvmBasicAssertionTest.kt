/*
 * Copyright 2018 The Bazel Authors. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.bazel.kotlin

import org.junit.Test
import java.util.jar.JarFile
import kotlin.test.assertEquals

class KotlinJvmBasicAssertionTest : KotlinAssertionTestCase("src/test/data/jvm/basic") {
  @Test
  fun testResourceMerging() {
    jarTestCase(
      "test_embed_resources.jar",
      description = "The rules should support including resource directories"
    ) {
      assertContainsEntries(
        "testresources/AClass.class",
        "testresources/BClass.class",
        "src/test/data/jvm/basic/testresources/resources/one/alsoAFile.txt",
        "src/test/data/jvm/basic/testresources/resources/one/two/aFile.txt"
      )
    }
    jarTestCase(
      "test_merge_resourcesjar.jar",
      description = "the rules should support merging jars"
    ) {
      assertContainsEntries(
        "testresources/AClass.class",
        "testresources/BClass.class",
        "pkg/file.txt"
      )
    }
    jarTestCase(
      "test_merge_resourcesjar_no_srcs.jar",
      description = "the rules should merge the jars of a library without sources and resources"
    ) {
      assertContainsExactEntries("META-INF/", "META-INF/MANIFEST.MF", "pkg/", "pkg/file.txt")
      assertManifestStamped()
    }
    assertExecutableRunfileSucceeds(
      "test_merge_resourcesjar_no_srcs_consumer",
      description = "a consumer should read the merged entry through runtime_deps on the library"
    )
    jarTestCase(
      "test_merge_resourcesjar_overlap.jar",
      description = "the first resource jar should win an entry that two resource jars hold"
    ) {
      val content = getInputStream(getJarEntry("pkg/file.txt")).use { it.reader().readText() }
      check(content == "resourcejar_overlap") { "unexpected content of pkg/file.txt: $content" }
    }
    jarTestCase(
      "test_embed_resources_strip_prefix.jar",
      description = "the rules should support the resource_strip_prefix attribute"
    ) {
      assertContainsEntries(
        "testresources/",
        "testresources/AClass.class",
        "testresources/BClass.class",
        "one/",
        "one/alsoAFile.txt",
        "one/two/",
        "one/two/aFile.txt",
      )
    }
    jarTestCase(
      "conventional_strip_resources.jar",
      description = "the rules should support conventional prefix stripping"
    ) {
      assertContainsEntries("java_main.txt", "java_test.txt", "main.txt", "test.txt")
    }
  }

  @Test
  fun testSrcJarGeneration() {
    jarTestCase(
      "test_module_name_lib-sources.jar",
      description = "The rules should generate a source jar"
    ) {
      assertContainsEntries(
        "test/data/jvm/basic/helloworld/Main.kt"
      )
    }
  }

  @Test
  fun testPropogateDeps() {
    assertExecutableRunfileSucceeds(
      "propagation_rt_via_export_consumer",
      description = "Runtime deps should be inherited transitively from `exported` deps"
    )
    assertExecutableRunfileSucceeds(
      "propagation_rt_via_runtime_deps_consumer",
      description = "Runtime deps should be inherited transitively from `runtime_deps`"
    )
  }

  @Test
  fun testModuleNaming() {
    jarTestCase(
      "test_module_name_bin.jar",
      description = "A binary rule should support default module naming"
    ) {
      assertContainsEntries("META-INF/src_test_data_jvm_basic-test_module_name_bin.kotlin_module")
    }
    jarTestCase(
      "test_module_name_lib.jar",
      description = "A library rule should support default module naming"
    ) {
      assertContainsEntries("META-INF/src_test_data_jvm_basic-test_module_name_lib.kotlin_module")
    }
    jarTestCase(
      "test_module_name_attr_lib.jar",
      description = "The kotlin rules should support the module_name attribute"
    ) {
      assertContainsEntries("META-INF/hello-module.kotlin_module")
    }
  }

  /** The parts of a jar a fold normalizes, with the target's name taken out of the entry names. */
  private data class JarShape(
    val entries: List<String>,
    val methods: Map<String, Int>,
    val times: Map<String, java.time.LocalDateTime>,
    val targetLabel: String?,
    val injectingRuleKind: String?,
  )

  private fun JarFile.shape(targetName: String): JarShape {
    val entries = entries().toList()
    fun name(entry: String) = entry.replace(targetName, "<name>")
    return JarShape(
      entries = entries.map { name(it.name) },
      // singlejar deflates the manifest and the KotlinBuilder stores it; both deflate every other file.
      methods = entries.filter { it.name != JarFile.MANIFEST_NAME }.associate { name(it.name) to it.method },
      times = entries.associate { name(it.name) to it.timeLocal },
      targetLabel = manifest.mainAttributes.getValue("Target-Label")?.replace(targetName, "<name>"),
      injectingRuleKind = manifest.mainAttributes.getValue("Injecting-Rule-Kind"),
    )
  }

  @Test
  fun testBuilderWrittenJarHasTheShapeOfAFoldedJar() {
    // Both targets compile helloworld/Main.kt. test_manifest_lines_lib has manifest_lines, so singlejar folds its
    // jar; test_module_name_lib is Kotlin only, so the KotlinBuilder writes its jar and no fold runs.
    lateinit var folded: JarShape
    jarTestCase("test_manifest_lines_lib.jar", description = "A folded jar") {
      folded = shape("test_manifest_lines_lib")
    }
    jarTestCase(
      "test_module_name_lib.jar",
      description = "A jar the KotlinBuilder writes should have the entries, entry order, compression, entry " +
        "times and rule attributes of a folded jar",
    ) {
      val direct = shape("test_module_name_lib")
      assertEquals(
        listOf(
          "META-INF/",
          "META-INF/MANIFEST.MF",
          "META-INF/src_test_data_jvm_basic-<name>.kotlin_module",
          "helloworld/",
          "helloworld/Main.class",
        ),
        direct.entries,
      )
      assertEquals(folded, direct)
      assertEquals("kt_jvm_library", direct.injectingRuleKind)
      assertEquals(java.time.LocalDateTime.of(2010, 1, 1, 0, 0, 2), direct.times["helloworld/Main.class"])
    }
  }

  @Test
  fun testManifestLines() {
    jarTestCase(
      "test_manifest_lines_lib.jar",
      description = "The manifest_lines attribute should reach the manifest of the output jar next to the rule attributes"
    ) {
      assertManifestStamped()
      val attributes = manifest.mainAttributes
      check(attributes.getValue("Main-Class") == "helloworld.Main") { "unexpected Main-Class: ${attributes.getValue("Main-Class")}" }
      check(attributes.getValue("Premain-Class") == "helloworld.Main") { "unexpected Premain-Class: ${attributes.getValue("Premain-Class")}" }
    }
  }
}
