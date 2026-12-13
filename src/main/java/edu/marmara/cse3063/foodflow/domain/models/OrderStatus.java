package edu.marmara.cse3063.foodflow.domain.models;

/** The states of an order (BR-14). */
public enum OrderStatus
{
    CHECKOUT,
    PLACED,
    ACCEPTED,
    READY,
    PICKED_UP,
    DELIVERED,
    REJECTED,
    CANCELLED
}
