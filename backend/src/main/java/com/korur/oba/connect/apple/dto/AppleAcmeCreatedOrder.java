package com.korur.oba.connect.apple.dto;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.response.AppleAcmeOrderResponse;

/**
 * A new order: its id, for the Location header, and its order object.
 *
 * @param orderId the order
 * @param order   the order object
 */
public record AppleAcmeCreatedOrder(UUID orderId, AppleAcmeOrderResponse order) {
}
