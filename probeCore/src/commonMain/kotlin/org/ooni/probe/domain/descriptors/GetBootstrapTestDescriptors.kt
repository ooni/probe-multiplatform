package org.ooni.probe.domain.descriptors

import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.ooni.probe.core.BootstrapDescriptorDecoder
import org.ooni.probe.core.DescriptorAssetProvider
import org.ooni.probe.core.DescriptorAssetSet
import org.ooni.probe.data.models.Descriptor
import kotlin.coroutines.CoroutineContext

/**
 * Decodes the descriptors bundled with the host app. [assetProvider] reads the raw JSON from
 * wherever the host ships it (Compose resources in the apps, classpath resources in the CLI).
 */
class GetBootstrapTestDescriptors(
    json: Json,
    private val assetProvider: DescriptorAssetProvider,
    private val backgroundContext: CoroutineContext,
    private val assetSet: DescriptorAssetSet = DescriptorAssetSet.Ooni,
) {
    private val decoder = BootstrapDescriptorDecoder(json)

    suspend operator fun invoke(): List<Descriptor> =
        withContext(backgroundContext) {
            decoder.decode(assetProvider, assetSet)
        }
}
