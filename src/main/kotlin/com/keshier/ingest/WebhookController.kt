package com.keshier.ingest

import com.keshier.catalog.CatalogRepository
import com.keshier.common.NotFoundException
import com.keshier.providers.ProviderRegistry
import io.micrometer.core.instrument.MeterRegistry
import org.slf4j.LoggerFactory
import org.springframework.http.ResponseEntity
import org.springframework.stereotype.Service
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@Service
class WebhookIngestService(
    private val catalogRepository: CatalogRepository,
    private val providerRegistry: ProviderRegistry,
    private val webhookEventRepository: WebhookEventRepository,
    private val meterRegistry: MeterRegistry,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    fun ingest(
        providerKey: String,
        accountKey: String,
        rawBody: ByteArray,
        headers: Map<String, String>,
    ) {
        val account = catalogRepository.findActiveProviderAccount(providerKey, accountKey)
            ?: throw NotFoundException(
                "provider_account_not_found",
                "Active provider account not found: $providerKey/$accountKey",
            )

        val provider = providerRegistry.get(account.provider)
        val events = provider.verifyAndParse(account, rawBody, headers)

        for (event in events) {
            val inserted = webhookEventRepository.insertIfAbsent(account.id, event)
            meterRegistry.counter(
                "keshier.webhooks.received",
                "provider", account.provider,
                "account", account.key,
                "duplicate", (!inserted).toString(),
            ).increment()

            if (inserted) {
                log.info(
                    "Webhook enqueued: provider={} account={} eventId={} type={} kind={}",
                    account.provider,
                    account.key,
                    event.eventId,
                    event.eventType,
                    event.kind,
                )
            } else {
                log.info(
                    "Duplicate webhook ignored: provider={} account={} eventId={}",
                    account.provider,
                    account.key,
                    event.eventId,
                )
            }
        }
    }
}

@RestController
@RequestMapping("/webhooks")
class WebhookController(
    private val webhookIngestService: WebhookIngestService,
) {

    @PostMapping("/{provider}/{account}")
    fun receive(
        @PathVariable provider: String,
        @PathVariable account: String,
        @RequestBody rawBody: ByteArray,
        @RequestHeader headers: Map<String, String>,
    ): ResponseEntity<Map<String, String>> {
        webhookIngestService.ingest(provider, account, rawBody, headers)
        return ResponseEntity.ok(mapOf("status" to "accepted"))
    }
}
