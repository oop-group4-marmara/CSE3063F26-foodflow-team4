package edu.marmara.cse3063.foodflow.domain.models;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CartTest {

    private Cart cart;
    private Restaurant restaurant1;
    private Restaurant restaurant2;

    @BeforeEach
    void setUp() throws Exception {
        cart = new Cart();

        MenuItem item1 = new MenuItem("R01-01", "Lahmacun", "Main", 140.0);
        MenuItem item2 = new MenuItem("R01-02", "Adana Kebap", "Main", 320.0);
        restaurant1 = new Restaurant("R01", "Kebapçı Mehmet", "Turkish", null, "Kadıköy", 25.0, new ArrayList<>(List.of(item1, item2)));

        MenuItem item3 = new MenuItem("R02-01", "Margherita", "Pizza", 320.0);
        restaurant2 = new Restaurant("R02", "Pizza Roma", "Italian", null, "Beşiktaş", 40.0, new ArrayList<>(List.of(item3)));
    }

    // BR-1
    @Test
    void testAddItemQuantity() throws Exception {
        cart.addItem(restaurant1, "R01-01", 2);

        assertEquals(1, cart.getLines().size());
        assertEquals(2, cart.getLines().getFirst().getQuantity());
        assertEquals(25.0, cart.getDeliveryFee());
    }

    // BR-1
    @Test
    void testAddItemQuantityBelowMinimum() {
        assertThrows(IllegalArgumentException.class, () -> cart.addItem(restaurant1, "R01-01", 0));
    }

    // BR-1
    @Test
    void testAddItemQuantityAboveMaximum() {
        assertThrows(IllegalArgumentException.class, () -> cart.addItem(restaurant1, "R01-01", 21));
    }

    // BR-3
    @Test
    void testAddItemAlreadyInCartIncreasesQuantity() throws Exception {
        cart.addItem(restaurant1, "R01-01", 5);
        cart.addItem(restaurant1, "R01-01", 3);

        assertEquals(1, cart.getLines().size());
        assertEquals(8, cart.getLines().getFirst().getQuantity());
    }

    // BR-1
    @Test
    void testAddItemAlreadyInCartIncreasesQuantityAboveMaximum() throws Exception {
        cart.addItem(restaurant1, "R01-01", 15);

        Exception exception = assertThrows(Exception.class, () -> cart.addItem(restaurant1, "R01-01", 6));
        assertTrue(exception.getMessage().contains("Cannot add item. Total quantity would exceed the maximum limit of 20."));
    }

    // BR-2
    @Test
    void testAddItemFromDifferentRestaurant() throws Exception {
        cart.addItem(restaurant1, "R01-01", 1);

        Exception exception = assertThrows(Exception.class, () -> cart.addItem(restaurant2, "R02-01", 1));
        assertTrue(exception.getMessage().contains("Adding an item from another restaurant is refused. Please empty the cart to continue."));
    }

    // BR-1
    @Test
    void testRemoveItemDecreasesQuantity() throws Exception {
        cart.addItem(restaurant1, "R01-01", 3);
        cart.removeItem("R01-01");

        assertEquals(2, cart.getLines().getFirst().getQuantity());
    }

    // BR-1 & BR-3
    @Test
    void testRemoveItemDeletesLineIfQuantityIsOne() throws Exception {
        cart.addItem(restaurant1, "R01-01", 1);
        cart.removeItem("R01-01");

        assertTrue(cart.getLines().isEmpty());
        assertNull(cart.getRestaurant());
        assertEquals(0.0, cart.getDeliveryFee());
        assertEquals(0.0, cart.getTotal());
    }

    // BR-1
    @Test
    void testChangeItemQuantity() throws Exception {
        cart.addItem(restaurant1, "R01-01", 5);
        cart.changeQuantity("R01-01", 12);

        assertEquals(12, cart.getLines().getFirst().getQuantity());
    }

    // BR-1
    @Test
    void testChangeItemQuantityToZeroRemovesLine() throws Exception {
        cart.addItem(restaurant1, "R01-01", 5);
        cart.changeQuantity("R01-01", 0);

        assertTrue(cart.getLines().isEmpty());
        assertNull(cart.getRestaurant());
        assertEquals(0.0, cart.getTotal());
    }

    // BR-2
    @Test
    void testEmptiedCartAcceptsAnotherRestaurant() throws Exception {
        cart.addItem(restaurant1, "R01-01", 1);
        cart.removeItem("R01-01");
        cart.addItem(restaurant2, "R02-01", 1);

        assertEquals("Margherita", cart.getLines().getFirst().getMenuItem().getName());
        assertEquals(40.0, cart.getDeliveryFee());
    }

    @Test
    void testChangeQuantityOfMissingItemIsRefused() throws Exception {
        cart.addItem(restaurant1, "R01-01", 1);

        assertThrows(Exception.class, () -> cart.changeQuantity("R01-02", 0));
        assertThrows(Exception.class, () -> cart.changeQuantity("R01-02", 3));
        assertEquals(1, cart.getLines().size());
    }

    // BR-1
    @Test
    void testChangeItemQuantityOutsideRange() {
        assertThrows(IllegalArgumentException.class, () -> cart.changeQuantity("R01-01", 25));
        assertThrows(IllegalArgumentException.class, () -> cart.changeQuantity("R01-01", -5));
    }

    // BR-5
    @Test
    void testCartTotalsCalculation() throws Exception {
        cart.addItem(restaurant1, "R01-01", 2);
        cart.addItem(restaurant1, "R01-02", 1);

        assertEquals(600.0, cart.getSubtotal());
        assertEquals(625.0, cart.getTotal());
    }

    // BR-2
    @Test
    void testEmptyCartClearsLines() throws Exception {
        cart.addItem(restaurant1, "R01-01", 2);
        cart.emptyCart();

        assertTrue(cart.getLines().isEmpty());
        assertNull(cart.getRestaurant());
    }

    // 8a: System reports that the cart is empty
    @Test
    void testViewEmptyCartThrowsException() {
        Exception exception = assertThrows(Exception.class, () -> cart.viewItems());
        assertEquals("The cart is empty.", exception.getMessage());
    }

    // BR-5
    @Test
    void testViewCartReturnsCorrectDetails() throws Exception {
        cart.addItem(restaurant1, "R01-01", 2);

        var lines = cart.viewItems();

        assertEquals(1, lines.size());
        assertEquals("Lahmacun", lines.getFirst().getMenuItem().getName());
        assertEquals(140.0, lines.getFirst().getMenuItem().getPrice());
        assertEquals(2, lines.getFirst().getQuantity());
        assertEquals(280.0, lines.getFirst().getLineTotal());
        assertEquals(280.0, cart.getSubtotal());
        assertEquals(25.0, cart.getDeliveryFee());
        assertEquals(305.0, cart.getTotal());
    }

    @Test
    void activeCustomerCanAddAnItemWithWhitespaceAroundItsId()
    {
        Customer customer = new Customer("Alice", "alice@example.com", new Address("Kadıköy", "Moda Street"));
        customer.getCart().addItem(restaurant1, " R01-01 ", 2);

        assertEquals("Kebapçı Mehmet", customer.getCart().getRestaurant().getName());
        assertEquals("R01-01", customer.getCart().getLines().getFirst().getMenuItem().getId());
        assertEquals(2, customer.getCart().getLines().getFirst().getQuantity());
    }

    @Test
    void rejectedAdditionPreservesTheCustomersCart()
    {
        Customer customer = new Customer("Alice", "alice@example.com", new Address("Kadıköy", "Moda Street"));
        customer.getCart().addItem(restaurant1, "R01-01", 1);
        assertThrows(IllegalStateException.class, () -> customer.getCart().addItem(restaurant2, "R02-01", 1));

        assertEquals(1, customer.getCart().getLines().size());
        assertSame(restaurant1, customer.getCart().getRestaurant());
    }

    @Test
    void removingTheWholeLineAlsoRemovesItsDeliveryFee()
    {
        cart.addItem(restaurant1, "R01-01", 3);
        cart.changeQuantity(" R01-01 ", 0);

        assertTrue(cart.getLines().isEmpty());
        assertNull(cart.getRestaurant());
        assertEquals(0.0, cart.getTotal());
    }
}
