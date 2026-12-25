import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

// 1. Enum: controls all valid order-status transitions.
enum OrderStatus {
    PENDING("Waiting for payment"),
    PAID("Paid, waiting to be shipped"),
    SHIPPED("On the way to the customer"),
    DELIVERED("Delivered to the customer"),
    CANCELLED("Cancelled");

    private final String label;

    OrderStatus(String label) { this.label = label; }
    public String getLabel() { return label; }

    public boolean canMoveTo(OrderStatus next) {
        if (next == null) return false;
        switch (this) {
            case PENDING: return next == PAID || next == CANCELLED;
            case PAID: return next == SHIPPED || next == CANCELLED;
            case SHIPPED: return next == DELIVERED;
            default: return false;
        }
    }
}

// 2. Abstract parent product.
abstract class Product {
    private final String id;
    private final String name;
    private final double basePrice;

    public Product(String id, String name, double basePrice) {
        if (id == null || id.trim().isEmpty()) throw new IllegalArgumentException("Product ID cannot be empty.");
        if (name == null || name.trim().isEmpty()) throw new IllegalArgumentException("Product name cannot be empty.");
        if (basePrice <= 0) throw new IllegalArgumentException("Base price must be greater than 0.");
        this.id = id.trim();
        this.name = name.trim();
        this.basePrice = basePrice;
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public double getBasePrice() { return basePrice; }

    protected void validateQuantity(int quantity) {
        if (quantity < 1) throw new IllegalArgumentException("Quantity must be at least 1.");
    }

    public abstract double calculateItemTotal(int quantity);
    public abstract String getPricingNote();
}

class RegularProduct extends Product {
    public RegularProduct(String id, String name, double basePrice) {
        super(id, name, basePrice);
    }
    @Override public double calculateItemTotal(int quantity) {
        validateQuantity(quantity);
        return getBasePrice() * quantity;
    }
    @Override public String getPricingNote() { return "Standard price"; }
}

class BulkProduct extends Product {
    private final int bulkThreshold;
    private final double discountPercent;

    public BulkProduct(String id, String name, double basePrice, int bulkThreshold, double discountPercent) {
        super(id, name, basePrice);
        if (bulkThreshold < 2) throw new IllegalArgumentException("Bulk threshold must be at least 2.");
        if (discountPercent <= 0 || discountPercent > 50)
            throw new IllegalArgumentException("Discount must be greater than 0 and at most 50.");
        this.bulkThreshold = bulkThreshold;
        this.discountPercent = discountPercent;
    }

    @Override public double calculateItemTotal(int quantity) {
        validateQuantity(quantity);
        double total = getBasePrice() * quantity;
        if (quantity >= bulkThreshold) total -= total * discountPercent / 100.0;
        return total;
    }
    @Override public String getPricingNote() {
        return String.format("%.0f%% off when buying %d or more", discountPercent, bulkThreshold);
    }
}

class FragileProduct extends Product {
    private final double packagingFee;

    public FragileProduct(String id, String name, double basePrice, double packagingFee) {
        super(id, name, basePrice);
        if (packagingFee < 0) throw new IllegalArgumentException("Packaging fee must be 0 or more.");
        this.packagingFee = packagingFee;
    }

    @Override public double calculateItemTotal(int quantity) {
        validateQuantity(quantity);
        return (getBasePrice() + packagingFee) * quantity;
    }
    @Override public String getPricingNote() {
        return String.format("+ %.2f packaging fee per unit", packagingFee);
    }
}

// 3. An order line delegates price calculation to Product.
class OrderItem {
    private final Product product;
    private int quantity;

    public OrderItem(Product product, int quantity) {
        if (product == null) throw new IllegalArgumentException("Product cannot be null.");
        if (quantity < 1 || quantity > 50)
            throw new IllegalArgumentException("Quantity must be between 1 and 50.");
        this.product = product;
        this.quantity = quantity;
    }
    public Product getProduct() { return product; }
    public int getQuantity() { return quantity; }
    public double getTotal() { return product.calculateItemTotal(quantity); }

    public void increaseQuantity(int extra) {
        if (extra < 1) throw new IllegalArgumentException("Additional quantity must be at least 1.");
        if (quantity + extra > 50)
            throw new IllegalArgumentException("Combined quantity cannot exceed 50.");
        quantity += extra;
    }
}

// 4. Payment interface and implementations.
interface PaymentMethod {
    String getName();
    double calculateFee(double orderTotal);
    boolean pay(double amount);
}

class CashOnDelivery implements PaymentMethod {
    public String getName() { return "Cash on Delivery"; }
    public double calculateFee(double orderTotal) { return 25.00; }
    public boolean pay(double amount) { return amount <= 5000.00; }
}

class CardPayment implements PaymentMethod {
    private final String cardHolderName;
    private final String cardNumber;
    private double availableLimit;

    public CardPayment(String cardHolderName, String cardNumber, double availableLimit) {
        if (cardHolderName == null || cardHolderName.trim().isEmpty())
            throw new IllegalArgumentException("Card holder name cannot be empty.");
        if (cardNumber == null || !cardNumber.matches("\\d{16}"))
            throw new IllegalArgumentException("Card number must be exactly 16 digits.");
        if (availableLimit <= 0) throw new IllegalArgumentException("Available limit must be greater than 0.");
        this.cardHolderName = cardHolderName.trim();
        this.cardNumber = cardNumber;
        this.availableLimit = availableLimit;
    }
    public String getName() { return "Card ending " + cardNumber.substring(12); }
    public double calculateFee(double orderTotal) { return orderTotal * 0.02; }
    public boolean pay(double amount) {
        if (amount > availableLimit) return false;
        availableLimit -= amount;
        return true;
    }
}

class WalletPayment implements PaymentMethod {
    private final String phoneNumber;
    private double balance;

    public WalletPayment(String phoneNumber, double balance) {
        if (phoneNumber == null || !phoneNumber.matches("01\\d{9}"))
            throw new IllegalArgumentException("Phone number must be exactly 11 digits and start with 01.");
        if (balance < 0) throw new IllegalArgumentException("Wallet balance must be 0 or more.");
        this.phoneNumber = phoneNumber;
        this.balance = balance;
    }
    public String getName() { return "Wallet " + phoneNumber; }
    public double calculateFee(double orderTotal) { return 0.00; }
    public boolean pay(double amount) {
        if (balance < amount) return false;
        balance -= amount;
        return true;
    }
}

// 5. Order: business rules live here, not in Main.
class Order {
    private final String orderId;
    private final String customerName;
    private final List<OrderItem> items = new ArrayList<>();
    private OrderStatus status = OrderStatus.PENDING;
    private String paymentMethodName = "";
    private double paymentFee = 0;
    private double amountPaid = 0;

    public Order(String orderId, String customerName) {
        if (customerName == null || customerName.trim().isEmpty())
            throw new IllegalArgumentException("Customer name cannot be empty.");
        this.orderId = orderId;
        this.customerName = customerName.trim();
    }

    public String getOrderId() { return orderId; }
    public String getCustomerName() { return customerName; }
    public OrderStatus getStatus() { return status; }
    public String getPaymentMethodName() { return paymentMethodName; }
    public double getPaymentFee() { return paymentFee; }
    public double getAmountPaid() { return amountPaid; }
    public List<OrderItem> getItems() { return List.copyOf(items); }

    private void changeStatus(OrderStatus next) {
        if (!status.canMoveTo(next))
            throw new IllegalStateException("Cannot move order " + orderId + " from " + status + " to " + next + ".");
        status = next;
    }

    public OrderItem addItem(Product product, int quantity) {
        if (status != OrderStatus.PENDING)
            throw new IllegalStateException("Items can only be changed while the order is PENDING. Current status: " + status);
        if (product == null) throw new IllegalArgumentException("Product cannot be null.");
        if (quantity < 1 || quantity > 50)
            throw new IllegalArgumentException("Quantity must be between 1 and 50.");
        for (OrderItem item : items) {
            if (item.getProduct().getId().equalsIgnoreCase(product.getId())) {
                item.increaseQuantity(quantity);
                return item;
            }
        }
        OrderItem item = new OrderItem(product, quantity);
        items.add(item);
        return item;
    }

    public void removeItem(String productId) {
        if (status != OrderStatus.PENDING)
            throw new IllegalStateException("Items can only be changed while the order is PENDING. Current status: " + status);
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).getProduct().getId().equalsIgnoreCase(productId.trim())) {
                items.remove(i);
                return;
            }
        }
        throw new IllegalArgumentException("Product " + productId.trim() + " is not in order " + orderId + ".");
    }

    public double calculateTotal() {
        double total = 0;
        for (OrderItem item : items) total += item.getTotal();
        return total;
    }

    public boolean pay(PaymentMethod method) {
        if (method == null) throw new IllegalArgumentException("Payment method cannot be null.");
        if (status != OrderStatus.PENDING)
            throw new IllegalStateException("Cannot pay for order " + orderId + " while status is " + status + ".");
        if (items.isEmpty()) throw new IllegalStateException("Cannot pay for an empty order.");
        double total = calculateTotal();
        double fee = method.calculateFee(total);
        double amount = total + fee;
        if (!method.pay(amount)) return false;
        paymentMethodName = method.getName();
        paymentFee = fee;
        amountPaid = amount;
        changeStatus(OrderStatus.PAID);
        return true;
    }

    public void ship() { changeStatus(OrderStatus.SHIPPED); }
    public void deliver() { changeStatus(OrderStatus.DELIVERED); }

    public double cancel() {
        double refund;
        if (status == OrderStatus.PENDING) refund = 0.00;
        else if (status == OrderStatus.PAID) refund = calculateTotal();
        else throw new IllegalStateException("Cannot move order " + orderId + " from " + status + " to CANCELLED.");
        changeStatus(OrderStatus.CANCELLED);
        return refund;
    }
}

// 6. Store owns the catalog and orders.
class Store {
    private final List<Product> catalog = new ArrayList<>();
    private final List<Order> orders = new ArrayList<>();
    private int nextOrderNumber = 1001;

    public Store() {
        catalog.add(new RegularProduct("P1", "Wireless Mouse", 350.00));
        catalog.add(new BulkProduct("P2", "USB-C Cable", 120.00, 5, 10));
        catalog.add(new FragileProduct("P3", "Glass Vase", 480.00, 30));
        catalog.add(new BulkProduct("P4", "Notebook A5", 45.00, 10, 15));
        catalog.add(new RegularProduct("P5", "Desk Lamp", 900.00));
        catalog.add(new FragileProduct("P6", "Ceramic Mug Set", 260.00, 20));
    }

    public List<Product> getCatalog() { return List.copyOf(catalog); }

    public Product findProduct(String productId) {
        String key = productId == null ? "" : productId.trim();
        for (Product p : catalog) if (p.getId().equalsIgnoreCase(key)) return p;
        throw new IllegalArgumentException("Product not found: " + key.toUpperCase());
    }

    public Order createOrder(String customerName) {
        String id = "ORD-" + nextOrderNumber;
        Order order = new Order(id, customerName);
        orders.add(order);
        nextOrderNumber++;
        return order;
    }

    public Order findOrder(String orderId) {
        String key = orderId == null ? "" : orderId.trim();
        for (Order o : orders) if (o.getOrderId().equalsIgnoreCase(key)) return o;
        throw new IllegalArgumentException("Order not found: " + key.toUpperCase());
    }

    public List<Order> getAllOrders() { return List.copyOf(orders); }
}

// 7. Main is responsible only for input/output and menu navigation.
public class Main {
    private static final Scanner scanner = new Scanner(System.in);
    private static final Store store = new Store();

    private static String read(String prompt) {
        System.out.print(prompt);
        return scanner.nextLine().trim();
    }

    private static int readInt(String prompt) {
        String value = read(prompt);
        try { return Integer.parseInt(value); }
        catch (NumberFormatException ex) { throw new IllegalArgumentException("Please enter a valid number."); }
    }

    private static double readDouble(String prompt) {
        String value = read(prompt);
        try {
            double number = Double.parseDouble(value);
            if (!Double.isFinite(number)) throw new NumberFormatException();
            return number;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Please enter a valid number.");
        }
    }

    private static String money(double amount) { return String.format("%.2f", amount); }

    private static void viewProducts() {
        System.out.println("\n--- Product Catalog ---");
        System.out.printf("%-5s %-22s %-10s %s%n", "ID", "Name", "Price", "Pricing");
        for (Product p : store.getCatalog())
            System.out.printf("%-5s %-22s %-10s %s%n", p.getId(), p.getName(), money(p.getBasePrice()), p.getPricingNote());
    }

    private static void createOrder() {
        Order o = store.createOrder(read("Customer name: "));
        System.out.println("Order " + o.getOrderId() + " created for " + o.getCustomerName() + ". Status: " + o.getStatus());
    }

    private static void addProduct() {
        Order o = store.findOrder(read("Order ID: "));
        Product p = store.findProduct(read("Product ID: "));
        int quantity = readInt("Quantity: ");
        OrderItem item = o.addItem(p, quantity);
        System.out.println("Added " + quantity + " x " + p.getName() + " to " + o.getOrderId()
                + ". Now: quantity " + item.getQuantity() + ", line total " + money(item.getTotal()));
    }

    private static void removeProduct() {
        Order o = store.findOrder(read("Order ID: "));
        String id = read("Product ID: ");
        o.removeItem(id);
        System.out.println("Removed " + id.toUpperCase() + " from " + o.getOrderId()
                + ". New total: " + money(o.calculateTotal()));
    }

    private static void viewOrder() {
        Order o = store.findOrder(read("Order ID: "));
        System.out.println("\n----------------------------------------------");
        System.out.println("Order: " + o.getOrderId() + "        Customer: " + o.getCustomerName());
        System.out.println("Status: " + o.getStatus() + " (" + o.getStatus().getLabel() + ")");
        System.out.println("----------------------------------------------");
        if (o.getItems().isEmpty()) System.out.println("(no items yet)");
        else {
            System.out.printf("%-3s %-22s %-5s %s%n", "#", "Product", "Qty", "Line Total");
            int i = 1;
            for (OrderItem item : o.getItems())
                System.out.printf("%-3d %-22s %-5d %s%n", i++, item.getProduct().getName(),
                        item.getQuantity(), money(item.getTotal()));
        }
        System.out.println("----------------------------------------------");
        System.out.println("Order Total: " + money(o.calculateTotal()));
        if (!o.getPaymentMethodName().isEmpty()) {
            System.out.println("Paid with: " + o.getPaymentMethodName());
            System.out.println("Fee: " + money(o.getPaymentFee()) + " | Amount charged: " + money(o.getAmountPaid()));
        }
    }

    private static PaymentMethod createPaymentMethod() {
        System.out.println("Payment method: 1. Cash on Delivery  2. Card  3. Wallet");
        int choice = readInt("Choose method: ");
        switch (choice) {
            case 1: return new CashOnDelivery();
            case 2:
                String holder = read("Card holder name: ");
                String number = read("Card number: ");
                double limit = readDouble("Available limit: ");
                return new CardPayment(holder, number, limit);
            case 3:
                String phone = read("Phone number: ");
                double balance = readDouble("Balance: ");
                return new WalletPayment(phone, balance);
            default: throw new IllegalArgumentException("Invalid payment method choice.");
        }
    }

    private static void payOrder() {
        Order o = store.findOrder(read("Order ID: "));
        System.out.println("Order total: " + money(o.calculateTotal()));
        PaymentMethod method = createPaymentMethod();
        if (o.pay(method)) {
            System.out.println("Payment successful with " + method.getName() + ".");
            System.out.println("Order total: " + money(o.calculateTotal()) + " | Fee: "
                    + money(o.getPaymentFee()) + " | Amount charged: " + money(o.getAmountPaid()));
            System.out.println("Order " + o.getOrderId() + " is now " + o.getStatus() + ".");
        } else {
            System.out.println("Payment declined by " + method.getName() + ". Order "
                    + o.getOrderId() + " is still PENDING.");
        }
    }

    private static void shipOrder() {
        Order o = store.findOrder(read("Order ID: "));
        o.ship();
        System.out.println("Order " + o.getOrderId() + " is now SHIPPED.");
    }

    private static void deliverOrder() {
        Order o = store.findOrder(read("Order ID: "));
        o.deliver();
        System.out.println("Order " + o.getOrderId() + " is now DELIVERED.");
    }

    private static void cancelOrder() {
        Order o = store.findOrder(read("Order ID: "));
        double refund = o.cancel();
        System.out.println("Order " + o.getOrderId() + " is now CANCELLED.");
        if (refund > 0)
            System.out.println("Refund: " + money(refund) + " (the payment fee of "
                    + money(o.getPaymentFee()) + " is not refunded)");
        else System.out.println("No refund is needed.");
    }

    private static void viewAllOrders() {
        List<Order> orders = store.getAllOrders();
        if (orders.isEmpty()) { System.out.println("No orders yet."); return; }
        System.out.println("\n--- All Orders ---");
        System.out.printf("%-12s %-20s %-7s %-12s %s%n", "Order ID", "Customer", "Lines", "Total", "Status");
        for (Order o : orders)
            System.out.printf("%-12s %-20s %-7d %-12s %s%n", o.getOrderId(), o.getCustomerName(),
                    o.getItems().size(), money(o.calculateTotal()), o.getStatus());
    }

    private static void showMenu() {
        System.out.println("\n===== ShopEase Order Manager =====");
        System.out.println("1. View products");
        System.out.println("2. Create new order");
        System.out.println("3. Add product to order");
        System.out.println("4. Remove product from order");
        System.out.println("5. View order details");
        System.out.println("6. Pay for order");
        System.out.println("7. Ship order");
        System.out.println("8. Mark order as delivered");
        System.out.println("9. Cancel order");
        System.out.println("10. View all orders");
        System.out.println("0. Exit");
    }

    public static void main(String[] args) {
        boolean running = true;
        while (running) {
            showMenu();
            try {
                int choice = readInt("Choose an option: ");
                switch (choice) {
                    case 1: viewProducts(); break;
                    case 2: createOrder(); break;
                    case 3: addProduct(); break;
                    case 4: removeProduct(); break;
                    case 5: viewOrder(); break;
                    case 6: payOrder(); break;
                    case 7: shipOrder(); break;
                    case 8: deliverOrder(); break;
                    case 9: cancelOrder(); break;
                    case 10: viewAllOrders(); break;
                    case 0: System.out.println("Goodbye!"); running = false; break;
                    default: System.out.println("Error: Invalid option. Please choose a number from the menu.");
                }
            } catch (IllegalArgumentException | IllegalStateException ex) {
                System.out.println("Error: " + ex.getMessage());
            }
        }
    }
}
