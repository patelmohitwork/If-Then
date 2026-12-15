package work.mohitpatel.ifthen

import work.mohitpatel.ifthen.data.catalog.ApiCatalog
import work.mohitpatel.ifthen.data.catalog.ApiDocs
import work.mohitpatel.ifthen.data.model.ActionApiType
import work.mohitpatel.ifthen.data.model.TriggerApiType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiDocsTest {

    @Test
    fun everyTriggerAndActionApiHasDocumentation() {
        assertEquals(TriggerApiType.entries.size, ApiCatalog.triggerSpecs.size)
        assertEquals(ActionApiType.entries.size, ApiCatalog.actionSpecs.size)

        for (spec in ApiCatalog.triggerSpecs) {
            val doc = ApiDocs.forTrigger(spec)
            assertTrue("Missing whatItDoes for ${spec.type}", doc.whatItDoes.isNotBlank())
            assertTrue("Missing howItIsCalled for ${spec.type}", doc.howItIsCalled.isNotBlank())
            assertTrue("Missing howToUse for ${spec.type}", doc.howToUse.isNotBlank())
        }

        for (spec in ApiCatalog.actionSpecs) {
            val doc = ApiDocs.forAction(spec)
            assertTrue("Missing whatItDoes for ${spec.type}", doc.whatItDoes.isNotBlank())
            assertTrue("Missing howItIsCalled for ${spec.type}", doc.howItIsCalled.isNotBlank())
            assertTrue("Missing howToUse for ${spec.type}", doc.howToUse.isNotBlank())
        }
    }
}
