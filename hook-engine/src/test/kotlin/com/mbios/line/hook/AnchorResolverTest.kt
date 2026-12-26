package com.mbios.line.hook

import com.mbios.line.contract.FeatureId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnchorResolverTest {
    private class FakeLookup(private val presentClasses: Set<String>) : ClassLookup {
        override fun findClass(name: String): Class<*>? =
            if (name in presentClasses) String::class.java else null

        override fun declaredExecutables(className: String): List<ExecutableDescriptor> = emptyList()
    }

    @Test
    fun unverifiedAnchorNeverResolvesOrGuesses() {
        val resolver = AnchorResolver()
        val result = resolver.resolve("privacy.last_seen_send", FakeLookup(setOf("com.whatsapp.Conversation")))
        assertTrue(result is AnchorResolutionResult.Unverified)
        val unverified = result as AnchorResolutionResult.Unverified
        assertTrue(unverified.evidenceRef.startsWith("docs/rea-evidence.md#"))
    }

    @Test
    fun boundedRetriesExhaustAndCacheMissingState() {
        val spec = AnchorSpec(
            anchorId = "ui.test_nav",
            featureId = FeatureId.HOME_CHAT_LAYOUT,
            evidenceRef = "docs/rea-evidence.md#test",
            status = AnchorVerificationStatus.VERIFIED_CLASS,
            candidateClassNames = listOf("com.whatsapp.home.ui.MissingNav"),
            maxAttempts = 4,
        )
        val resolver = AnchorResolver(listOf(spec))
        val emptyLookup = FakeLookup(emptySet())

        val r1 = resolver.resolve("ui.test_nav", emptyLookup) as AnchorResolutionResult.Missing
        val r2 = resolver.resolve("ui.test_nav", emptyLookup) as AnchorResolutionResult.Missing
        val r3 = resolver.resolve("ui.test_nav", emptyLookup) as AnchorResolutionResult.Missing
        val r4 = resolver.resolve("ui.test_nav", emptyLookup) as AnchorResolutionResult.Missing
        val r5 = resolver.resolve("ui.test_nav", emptyLookup) as AnchorResolutionResult.Missing

        assertEquals(1, r1.attemptsUsed)
        assertEquals(2, r2.attemptsUsed)
        assertEquals(3, r3.attemptsUsed)
        assertEquals(4, r4.attemptsUsed)
        // After exhaustion, cached result prevents repeated scanning / spam.
        assertEquals(4, r5.attemptsUsed)
    }

    @Test
    fun resolvesStructuralPredicateAndDefaultCatalogContainsNoFabricatedObfuscatedNames() {
        val spec = AnchorSpec(
            anchorId = "ui.predicate_check",
            featureId = FeatureId.IOS_UI_STYLE,
            evidenceRef = "docs/rea-evidence.md#test",
            status = AnchorVerificationStatus.VERIFIED_CLASS,
            candidateClassNames = listOf("com.example.Sample"),
            methodPredicate = MethodPredicate(
                returnTypeName = "boolean",
                parameterTypeNames = listOf("java.lang.String"),
                isStatic = false,
            ),
        )
        val lookup = object : ClassLookup {
            override fun findClass(name: String): Class<*>? = String::class.java
            override fun declaredExecutables(className: String): List<ExecutableDescriptor> = listOf(
                object : ExecutableDescriptor {
                    override val signatureKey = "Sample#m1"
                    override val declaringClassName = className
                    override val returnTypeName = "boolean"
                    override val parameterTypeNames = listOf("java.lang.String")
                    override val isStatic = false
                },
            )
        }
        val res = AnchorResolver(listOf(spec)).resolve("ui.predicate_check", lookup)
        assertTrue(res is AnchorResolutionResult.Resolved)
        assertEquals("Sample#m1", (res as AnchorResolutionResult.Resolved).executable?.signatureKey)

        // Every MISSING_UNVERIFIED entry in AnchorCatalog must have zero fabricated candidateClassNames.
        val all = AnchorCatalog.verifiedAndTrackedAnchors()
        val unverified = all.filter { it.status == AnchorVerificationStatus.MISSING_UNVERIFIED }
        val verified = all.filter { it.status == AnchorVerificationStatus.VERIFIED_CLASS }
        assertEquals(33, all.size)
        assertEquals(33, all.map(AnchorSpec::anchorId).toSet().size)
        assertEquals(18, verified.size)
        assertEquals(15, unverified.size)
        assertTrue(unverified.all { it.candidateClassNames.isEmpty() })
        assertTrue(verified.all { it.candidateClassNames.isNotEmpty() })
        assertTrue(all.all { it.evidenceRef.startsWith("docs/rea-evidence.md#") })
    }

    @Test
    fun methodNamePredicateMatchesExactVerifiedReAnchorAndRejectsLookalikes() {
        val resolver = AnchorResolver()
        val lookup = object : ClassLookup {
            override fun findClass(name: String): Class<*>? =
                if (name == "X.13u") String::class.java else null

            override fun declaredExecutables(className: String): List<ExecutableDescriptor> = listOf(
                object : ExecutableDescriptor {
                    override val signatureKey = "X.13u#wrong(X.13u,boolean):void"
                    override val declaringClassName = className
                    override val methodName = "A09"
                    override val returnTypeName = "void"
                    override val parameterTypeNames = listOf("X.13u", "boolean")
                    override val isStatic = true
                },
                object : ExecutableDescriptor {
                    override val signatureKey = "X.13u#A00(X.13u,boolean):void"
                    override val declaringClassName = className
                    override val methodName = "A00"
                    override val returnTypeName = "void"
                    override val parameterTypeNames = listOf("X.13u", "boolean")
                    override val isStatic = true
                },
            )
        }
        val res = resolver.resolve("privacy.presence_send", lookup)
        assertTrue(res is AnchorResolutionResult.Resolved)
        assertEquals("X.13u#A00(X.13u,boolean):void", (res as AnchorResolutionResult.Resolved).executable?.signatureKey)

        // Lookalike-only class or default empty methodName getter must NOT resolve.
        val lookalikeOnly = object : ClassLookup {
            override fun findClass(name: String): Class<*>? =
                if (name == "X.13u") String::class.java else null

            override fun declaredExecutables(className: String): List<ExecutableDescriptor> = listOf(
                object : ExecutableDescriptor {
                    override val signatureKey = "X.13u#default_name(X.13u,boolean):void"
                    override val declaringClassName = className
                    override val returnTypeName = "void"
                    override val parameterTypeNames = listOf("X.13u", "boolean")
                    override val isStatic = true
                },
                object : ExecutableDescriptor {
                    override val signatureKey = "X.13u#A09(X.13u,boolean):void"
                    override val declaringClassName = className
                    override val methodName = "A09"
                    override val returnTypeName = "void"
                    override val parameterTypeNames = listOf("X.13u", "boolean")
                    override val isStatic = true
                },
            )
        }
        val miss = AnchorResolver().resolve("privacy.presence_send", lookalikeOnly)
        assertTrue(miss is AnchorResolutionResult.Missing)
    }
}
