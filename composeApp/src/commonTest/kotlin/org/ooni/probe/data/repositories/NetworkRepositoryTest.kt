package org.ooni.probe.data.repositories

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDateTime
import org.ooni.probe.data.models.NetworkModel
import org.ooni.probe.di.Dependencies
import org.ooni.testing.createTestDatabaseDriver
import org.ooni.testing.factories.NetworkModelFactory
import org.ooni.testing.factories.ResultModelFactory
import kotlin.math.absoluteValue
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class NetworkRepositoryTest {
    private lateinit var subject: NetworkRepository
    private lateinit var resultRepository: ResultRepository

    @BeforeTest
    fun before() {
        val database = Dependencies.buildDatabase(::createTestDatabaseDriver)
        subject = NetworkRepository(
            database = database,
            backgroundContext = Dispatchers.Default,
        )
        resultRepository = ResultRepository(
            database = database,
            backgroundContext = Dispatchers.Default,
        )
    }

    @Test
    fun createIf_WithIdOnlyUpdates() =
        runTest {
            val model =
                NetworkModelFactory.build(id = NetworkModel.Id(Random.nextLong().absoluteValue))

            subject.createIfNew(model)
            val result = subject.list().first().first()

            assertEquals(model, result)
        }

    @Test
    fun createIfNew_WithSameValuesDoesNotCreate() =
        runTest {
            val model1 =
                NetworkModelFactory.build(id = NetworkModel.Id(Random.nextLong().absoluteValue))
            val model2 = model1.copy(id = null)

            subject.createIfNew(model1)
            val modelId2 = subject.createIfNew(model2)

            assertEquals(modelId2, model1.id)
        }

    @Test
    fun deleteWithoutResult() =
        runTest {
            val modelIdWithResult =
                subject.createIfNew(NetworkModelFactory.build(id = NetworkModel.Id(1L)))
            resultRepository.createOrUpdate(ResultModelFactory.build(networkId = modelIdWithResult))
            // without result
            subject.createIfNew(NetworkModelFactory.build(id = NetworkModel.Id(2L)))

            assertEquals(1, subject.deleteWithoutResult().await())
        }

    @Test
    fun observeLatestUsed_returnsNetworkOfMostRecentResult() =
        runTest {
            val italy = subject.createIfNew(NetworkModelFactory.build(id = NetworkModel.Id(1L), countryCode = "IT"))
            val brazil = subject.createIfNew(NetworkModelFactory.build(id = NetworkModel.Id(2L), countryCode = "BR"))

            // Italy, then Brazil, then back to the existing Italy network (lower id)
            listOf(italy to 1, brazil to 2, italy to 3).forEach { (networkId, hour) ->
                resultRepository.createOrUpdate(
                    ResultModelFactory.build(
                        networkId = networkId,
                        startTime = LocalDateTime(2026, 1, 1, hour, 0),
                    ),
                )
            }

            assertEquals("IT", subject.observeLatestUsed().first()?.countryCode)
        }

    @Test
    fun observeLatestUsed_withoutResultsIsNull() =
        runTest {
            subject.createIfNew(NetworkModelFactory.build(id = NetworkModel.Id(1L), countryCode = "IT"))

            assertEquals(null, subject.observeLatestUsed().first())
        }
}
