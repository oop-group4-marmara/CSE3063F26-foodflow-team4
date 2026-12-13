package edu.marmara.cse3063.foodflow.domain.models;

import edu.marmara.cse3063.foodflow.domain.repositories.ICustomerRepository;
import edu.marmara.cse3063.foodflow.domain.repositories.IDistrictRepository;
import edu.marmara.cse3063.foodflow.domain.repositories.IOrderRepository;
import edu.marmara.cse3063.foodflow.domain.repositories.IRestaurantRepository;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * A registered customer with an address, a cart and orders.
 *
 * <p>GRASP Creator: creates Order in placeOrder(), because it has the
 * initializing data (cart, address).
 */
public class Customer
{
    private static ICustomerRepository customerRepository;
    private static IRestaurantRepository restaurantRepository;
    private static IOrderRepository orderRepository;
    private static IDistrictRepository districtRepository;
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}$");

    private static final int NAME_MIN_LENGTH = 2;
    private static final int NAME_MAX_LENGTH = 50;

    private static final Pattern NAME_PATTERN =
            Pattern.compile("^\\p{L}[\\p{L} '.-]*$");

    private String name;
    private final String email;
    private Address address;
    private final Cart cart = new Cart();

    /** Creates a customer with a valid name and address. */
    public Customer(String name, String email, Address address)
    {
        setName(name);
        if (email == null)
        {
            throw new IllegalArgumentException("Email cannot be null.");
        }
        this.email = email;
        setAddress(address);
        if (!email.contains("@"))
        {
            throw new IllegalArgumentException("Email must contain @.");
        }
    }

    /** Connects the repositories the customer needs. */
    public static void setRepositories(ICustomerRepository customers, IRestaurantRepository restaurants,
                                       IOrderRepository orders, IDistrictRepository districts)
    {
        if (customers == null || restaurants == null || orders == null || districts == null)
        {
            throw new IllegalArgumentException("Repositories cannot be null.");
        }
        customerRepository = customers;
        restaurantRepository = restaurants;
        orderRepository = orders;
        districtRepository = districts;
    }

    /** Finds a customer by e-mail (case is ignored). */
    public static Optional<Customer> findByEmail(String email)
    {
        if (email == null || email.isBlank())
        {
            throw new IllegalArgumentException("E-mail cannot be empty.");
        }
        return customerRepository.findByEmail(email.trim().toLowerCase(Locale.ROOT));
    }

    /** Returns the customer with this e-mail, or throws if not found. */
    public static Customer loginExisting(String email)
    {
        return findByEmail(email).orElseThrow(() -> new IllegalArgumentException(
                "Customer with e-mail '" + email.trim().toLowerCase(Locale.ROOT) + "' not found."));
    }

    /** Checks that the e-mail is valid and not registered yet. */
    public static void validateRegistrationEmail(String email)
    {
        if (email == null || !EMAIL_PATTERN.matcher(email.trim()).matches())
        {
            throw new IllegalArgumentException("E-mail is not in the correct format: " + email);
        }
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        if (customerRepository.findByEmail(normalized).isPresent())
        {
            throw new IllegalStateException("E-mail '" + normalized
                    + "' is already registered. Please continue as an existing customer.");
        }
    }

    /** Registers and saves a new customer (F1). */
    public static Customer register(String name, String email, String district, String street)
    {
        String validName = validateName(name);
        validateRegistrationEmail(email);
        Customer customer = new Customer(validName, email.trim().toLowerCase(Locale.ROOT), new Address(district, street));
        customerRepository.save(customer);
        return customer;
    }

    private static String validateName(String name)
    {
        if (name == null || name.trim().isEmpty())
        {
            throw new IllegalArgumentException("Name cannot be empty.");
        }

        String normalized = name.trim().replaceAll("\\s+", " ");

        if (normalized.length() < NAME_MIN_LENGTH || normalized.length() > NAME_MAX_LENGTH)
        {
            throw new IllegalArgumentException(
                    "Name must be between " + NAME_MIN_LENGTH + " and " + NAME_MAX_LENGTH + " characters.");
        }
        if (!NAME_PATTERN.matcher(normalized).matches())
        {
            throw new IllegalArgumentException(
                    "Name can only contain letters, spaces, apostrophes, dots and hyphens: " + name);
        }
        return normalized;
    }

    /** Returns the customer name. */
    public String getName()
    {
        return name;
    }

    /** Changes the customer name. */
    public final void setName(String name)
    {
        if (name == null)
        {
            throw new IllegalArgumentException("Name cannot be null.");
        }
        this.name = name;
    }

    /** Returns the customer e-mail. */
    public String getEmail()
    {
        return email;
    }

    /** Returns the delivery address. */
    public Address getAddress()
    {
        return address;
    }

    /** Changes the delivery address. */
    public final void setAddress(Address address)
    {
        if (address == null)
        {
            throw new IllegalArgumentException("Address cannot be null.");
        }
        this.address = address;
    }

    /** Returns the customer's cart. */
    public Cart getCart()
    {
        return cart;
    }

    /** Adds an item from an open restaurant to the cart. */
    public void addItemToCart(String restaurantId, String itemId, int quantity, Clock clock) {
        if (clock == null) {
            throw new IllegalArgumentException("Clock cannot be null.");
        }

        if (restaurantId == null || restaurantId.isBlank()) {
            throw new IllegalArgumentException("Restaurant ID must not be blank.");
        }

        Restaurant restaurant = restaurantRepository.findById(restaurantId.strip()).orElse(null);
        
        if (restaurant == null) {
            throw new IllegalArgumentException("Restaurant not found.");
        }

        if (!restaurant.isOpen(clock)) {
            throw new IllegalStateException("Restaurant is closed.");
        }

        if (itemId == null || itemId.isBlank()) {
            throw new IllegalArgumentException("Item ID must not be blank.");
        }

        cart.addItem(restaurant, itemId, quantity);
    }

    /** Places the cart as an order with cash on delivery and empties the cart. */
    public Order placeOrder(String paymentMethod, Clock clock) {
        if (clock == null) {
            throw new IllegalArgumentException("Clock cannot be null.");
        }

        if (paymentMethod == null
            || !PaymentMethod.CASH_ON_DELIVERY.name().equals(paymentMethod.strip())) {
            throw new IllegalArgumentException("Cash on delivery is the supported payment method.");
        }

        Restaurant restaurant = cart.getRestaurant();
        if (restaurant != null && !restaurant.isOpen(clock)) {
            throw new IllegalStateException("Restaurant is closed.");
        }

        Order order = Order.checkout(this, PaymentMethod.CASH_ON_DELIVERY);
        restaurant = order.getRestaurant();

        if (order.getSubtotal() < restaurant.getMinimumBasket()) {
            throw new IllegalStateException(
                String.format(Locale.ROOT, "Minimum basket is %.2f TL.", restaurant.getMinimumBasket()));
        }

        order.place(LocalDateTime.now(clock));
        orderRepository.save(order);
        cart.emptyCart();
        return order;
    }

    /** Cancels one of the customer's PLACED orders (BR-13). */
    public void cancelOrder(int orderId)
    {
        Optional<Order> result = orderRepository.findById(orderId);
        if (result.isEmpty())
        {
            throw new IllegalArgumentException("Order not found.");
        }
        Order order = result.get();
        Customer owner = order.getCustomer();
        if (!owner.getEmail().equalsIgnoreCase(email))
        {
            throw new IllegalArgumentException("Order not found.");
        }
        order.cancel();
        orderRepository.save(order);
    }

    double deliveryFeeFor(Restaurant restaurant, Address deliveryAddress) {
        Optional<District> result = districtRepository.findByName(restaurant.getDistrict());
        if (result.isEmpty()) {
            throw new IllegalStateException(
                restaurant.getDistrict() + " isn't found.");
        }

        District district = result.get();
        return district.calculateDeliveryFeeTo(deliveryAddress.district());
    }

    /** Returns the customer's orders in ascending order number. */
    public List<Order> getOrders()
    {
        return orderRepository.findByCustomerEmail(email);
    }

    /** Refreshes an active cart after the owner may have changed its menu. */
    public Cart refreshCart()
    {
        if (!cart.isEmpty())
        {
            Restaurant current = restaurantRepository.findById(cart.getRestaurant().getId())
                    .orElseThrow(() -> new IllegalStateException("Restaurant not found."));
            cart.refreshFrom(current);
        }
        return cart;
    }

    /** Returns the distance-based fee for this customer's current address. */
    public double deliveryFeeFor(Restaurant restaurant)
    {
        return deliveryFeeFor(restaurant, address);
    }
}
