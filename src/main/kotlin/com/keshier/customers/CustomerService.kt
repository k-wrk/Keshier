package com.keshier.customers

import com.github.f4b6a3.ulid.UlidCreator
import com.keshier.common.ConflictException
import com.keshier.common.NotFoundException
import org.springframework.dao.DuplicateKeyException
import org.springframework.stereotype.Service

@Service
class CustomerService(private val customerRepository: CustomerRepository) {

    fun createOrGet(request: CreateCustomerRequest): Customer {
        val emailLower = request.email.trim().lowercase()
        val ulid = UlidCreator.getMonotonicUlid().toString()
        return customerRepository.createOrGetByEmail(
            id = ulid,
            emailLower = emailLower,
            name = request.name?.trim()?.ifEmpty { null },
            taxId = request.taxId?.trim()?.ifEmpty { null },
            country = request.country?.trim()?.uppercase()?.ifEmpty { null },
        )
    }

    fun getById(id: String): Customer =
        customerRepository.findById(id)
            ?: throw NotFoundException("customer_not_found", "Customer not found: $id")

    fun getByEmail(email: String): Customer {
        val emailLower = email.trim().lowercase()
        return customerRepository.findByEmail(emailLower)
            ?: throw NotFoundException("customer_not_found", "Customer not found for email: $emailLower")
    }

    fun update(id: String, request: UpdateCustomerRequest): Customer {
        val existing = getById(id)
        val newEmail = request.email?.trim()?.lowercase() ?: existing.email
        val newName = request.name?.trim() ?: existing.name
        val newTaxId = request.taxId?.trim() ?: existing.taxId
        val newCountry = request.country?.trim()?.uppercase() ?: existing.country

        return try {
            customerRepository.update(id, newEmail, newName, newTaxId, newCountry)
                ?: throw NotFoundException("customer_not_found", "Customer not found: $id")
        } catch (_: DuplicateKeyException) {
            throw ConflictException("email_already_in_use", "Email already in use: $newEmail")
        }
    }
}
