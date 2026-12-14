package com.keshier.customers

import jakarta.validation.Valid
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/v1/customers")
class CustomerController(private val customerService: CustomerService) {

    @PostMapping
    fun createOrGet(@Valid @RequestBody request: CreateCustomerRequest): CustomerResponse =
        CustomerResponse.from(customerService.createOrGet(request))

    @GetMapping
    fun findByEmail(@RequestParam email: String): CustomerResponse =
        CustomerResponse.from(customerService.getByEmail(email))

    @GetMapping("/{id}")
    fun getById(@PathVariable id: String): CustomerResponse =
        CustomerResponse.from(customerService.getById(id))

    @PatchMapping("/{id}")
    fun update(
        @PathVariable id: String,
        @Valid @RequestBody request: UpdateCustomerRequest,
    ): CustomerResponse =
        CustomerResponse.from(customerService.update(id, request))
}
