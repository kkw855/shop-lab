package com.shoplab.common

class ProductNotFoundException(productId: Long) :
    RuntimeException("Product not found: id=$productId")

class OrderNotFoundException(orderId: Long) :
    RuntimeException("Order not found: id=$orderId")

class InsufficientStockException(productId: Long, requested: Int, available: Int) :
    RuntimeException("Insufficient stock for product=$productId: requested=$requested, available=$available")

class NotificationFailedException(orderId: Long, reason: String = "Simulated notification failure") :
    RuntimeException("Notification failed for order=$orderId: $reason")
