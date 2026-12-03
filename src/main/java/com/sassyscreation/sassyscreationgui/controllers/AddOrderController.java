package com.sassyscreation.sassyscreationgui.controllers;

import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.stage.Stage;
import javafx.util.StringConverter;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URL;
import java.time.LocalDate;
import java.util.List;
import java.sql.SQLException;
import java.util.ArrayList;
import com.sassyscreation.sassyscreationgui.model.Order;
import com.sassyscreation.sassyscreationgui.dao.ProductDAO;
import com.sassyscreation.sassyscreationgui.dao.OrderDAO;

public class AddOrderController {

    /** Folder (inside resources) where all the FXML files live. */
    private static final String FXML_PATH = "/com/sassyscreation/sassyscreationgui/";

    private static final String FXML_ORDERS = "ORDERS.fxml";
    private static final String STOCK_NOTE_DEFAULT = "Stock is deducted when the order is saved";

    private static final int QTY_MIN = 1;
    private static final int QTY_MAX = 999;
    private static final ProductDAO productDAO = new ProductDAO();
    private static final OrderDAO orderDAO = new OrderDAO();


    // ---- Sidebar (set by <fx:include fx:id="sidebar"> in ADDORDER.fxml) ----
    @FXML private SidebarController sidebarController;

    // ---- Header ----
    @FXML private Label lblTitle;
    @FXML private Label lblStockNote;
    @FXML private Button btnBackOrders;

    // ---- Form ----
    @FXML private TextField tfFbName;
    @FXML private ComboBox<Product> cbOrderProduct;
    @FXML private TextField tfColor;
    @FXML private Spinner<Integer> spOrderQty;
    @FXML private TextField tfPrice;
    @FXML private DatePicker dpDate;
    @FXML private ToggleButton tbPickup;
    @FXML private ToggleButton tbMeetup;
    @FXML private ToggleGroup tgArr;
    @FXML private ComboBox<String> cbStatus;
    @FXML private Button btnCancelOrder;
    @FXML private Button btnSaveOrder;

    // =====================================================================
    // Placeholder model - replace with your real Product class / DAO.
    // =====================================================================
    public static class Product {
        private final int id;
        private final String name;
        private final BigDecimal price;
        private final int stock;
        private final boolean customizable;

        public Product(int id, String name, BigDecimal price, int stock, boolean customizable) {
            this.id = id;
            this.name = name;
            this.price = price;
            this.stock = stock;
            this.customizable = customizable;
        }

        public int getId() { return id; }
        public String getName() { return name; }
        public BigDecimal getPrice() { return price; }
        public int getStock() { return stock; }
        public boolean isCustomizable() { return customizable; }

        @Override
        public String toString() { return name; }
    }

    // =====================================================================
    // Init
    // =====================================================================
    @FXML
    private void initialize() {
        sidebarController.setActive("orders");

        dpDate.setValue(LocalDate.now());
        cbStatus.setValue("Pending");

        // Make sure one arrangement is always selected (no empty toggle state)
        tgArr.selectedToggleProperty().addListener((obs, oldT, newT) -> {
            if (newT == null && oldT != null) {
                oldT.setSelected(true);
            }
        });

        // Show product name in combo box
        cbOrderProduct.setConverter(new StringConverter<>() {
            @Override public String toString(Product p) { return p == null ? "" : p.getName(); }
            @Override public Product fromString(String s) { return null; }
        });
        cbOrderProduct.getItems().setAll(loadProducts());

        // When product changes: fill default price + show stock note
        cbOrderProduct.valueProperty().addListener((obs, oldP, p) -> onProductSelected(p));

        // Commit typed spinner text when focus is lost
        spOrderQty.focusedProperty().addListener((obs, wasFocused, isFocused) -> {
            if (!isFocused) {
                commitSpinner();
            }
        });

        // TODO: call sidebarController.setOrdersBadge(<pending order count from DB>)
    }


    // =====================================================================
    //  LOGIC: EDIT MODE
    //  editing == null means "new order". OrdersController calls editOrder()
    //  after the screen loads, which fills the form with the saved values.
    // =====================================================================
    private Order editing;

    public void editOrder(Order order) {
        editing = order;
        lblTitle.setText("Edit Order #" + order.getOrderId());
        btnSaveOrder.setText("Save changes");

        for (Product p : cbOrderProduct.getItems()) {
            if (p.getId() == order.getProductId()) {
                cbOrderProduct.setValue(p);
            }
        }
        tfFbName.setText(order.getCustomerName());
        tfColor.setText(order.getColor());
        spOrderQty.getValueFactory().setValue(order.getQuantity());
        tfPrice.setText(order.getUnitPrice().toPlainString());   // after the product, which fills the catalog price
        dpDate.setValue(order.getScheduleDate());
        cbStatus.setValue(order.getStatus());
        if ("Meetup".equals(order.getArrangement())) {
            tbMeetup.setSelected(true);
        } else {
            tbPickup.setSelected(true);
        }
    }

    private List<Product> loadProducts() {
        List<Product> list = new ArrayList<>();
        try {
            for (com.sassyscreation.sassyscreationgui.model.Product p : productDAO.getAllProducts()) {
                list.add(new Product(p.getProductId(), p.getName(), p.getPrice(),
                        p.getStockQuantity(), p.isCustomizable()));
            }
        } catch (SQLException e) {
            System.err.println("Could not load products: " + e.getMessage());
        }
        return list;
    }

    private void onProductSelected(Product p) {
        spOrderQty.setDisable(false);
        if (p == null) {
            lblStockNote.setText(STOCK_NOTE_DEFAULT);
            return;
        }
        tfPrice.setText(p.getPrice().toPlainString());
        if (p.isCustomizable()) {
            lblStockNote.setText("Made to order  \u2022  stock is not deducted");
        } else {
            lblStockNote.setText("In stock: " + p.getStock() + "  \u2022  " + STOCK_NOTE_DEFAULT);
        }
    }

    /** Parses whatever is typed in the spinner, clamps it, and writes it back. */
    private void commitSpinner() {
        int value;
        try {
            value = Integer.parseInt(spOrderQty.getEditor().getText().trim());
        } catch (NumberFormatException e) {
            value = QTY_MIN;
        }
        value = Math.max(QTY_MIN, Math.min(QTY_MAX, value));
        spOrderQty.getValueFactory().setValue(value);
        spOrderQty.getEditor().setText(String.valueOf(value));
    }

    // =====================================================================
    // Save
    // =====================================================================
    @FXML
    private void handleSaveOrder() {
        commitSpinner();

        String customer = tfFbName.getText() == null ? "" : tfFbName.getText().trim();
        Product product = cbOrderProduct.getValue();
        String color    = tfColor.getText() == null ? "" : tfColor.getText().trim();
        int qty         = spOrderQty.getValue() == null ? 0 : spOrderQty.getValue();
        LocalDate date  = dpDate.getValue();
        String status   = cbStatus.getValue();

        if (customer.isEmpty()) {
            warn("Please enter the customer name.");
            tfFbName.requestFocus();
            return;
        }
        if (product == null) {
            warn("Please select a product.");
            cbOrderProduct.requestFocus();
            return;
        }
        if (qty < QTY_MIN) {
            warn("Quantity must be at least 1.");
            spOrderQty.requestFocus();
            return;
        }
        // When editing, the pieces this order already holds are also available to it
        int available = product.getStock();
        if (editing != null && editing.getProductId() == product.getId()
                && !"Cancelled".equals(editing.getStatus())) {
            available = available + editing.getQuantity();
        }
        if (!product.isCustomizable() && !"Cancelled".equals(status) && qty > available) {
            warn("Not enough stock. Available: " + available);
            spOrderQty.requestFocus();
            return;
        }
        if (date == null) {
            warn("Please pick a date.");
            dpDate.requestFocus();
            return;
        }
        if (status == null || status.isBlank()) {
            warn("Please select a status.");
            cbStatus.requestFocus();
            return;
        }

        // Price: defaults to catalog price when left blank
        BigDecimal price;
        String priceText = tfPrice.getText() == null ? "" : tfPrice.getText().trim().replace(",", "");
        if (priceText.isEmpty()) {
            price = product.getPrice();
        } else {
            try {
                price = new BigDecimal(priceText);
            } catch (NumberFormatException e) {
                warn("Agreed price must be a valid number.");
                tfPrice.requestFocus();
                return;
            }
            if (price.signum() < 0) {
                warn("Agreed price cannot be negative.");
                tfPrice.requestFocus();
                return;
            }
        }

        String arrangement = tbMeetup.isSelected() ? "Meetup" : "Pickup";

        try {
            if (editing == null) {
                orderDAO.insertOrder(customer, product.getId(), color, qty, price, arrangement, date, status);
            } else {
                orderDAO.updateOrder(editing.getOrderId(), customer, product.getId(), color, qty,
                        price, arrangement, date, status);
            }
        } catch (SQLException e) {
            error("Could not save the order:\n" + e.getMessage());
            return;
        }

        success("Order saved", "The order for " + customer + " was saved successfully.");
        goOrders();
    }

    // =====================================================================
    // Navigation (Back and Cancel buttons)
    // =====================================================================
    @FXML
    private void goOrders() {
        navigate(FXML_ORDERS);
    }

    private Stage currentStage() {
        return (Stage) btnSaveOrder.getScene().getWindow();
    }

    private void navigate(String fxml) {
        try {
            URL resource = getClass().getResource(FXML_PATH + fxml);
            if (resource == null) {
                error(fxml + " was not found in the resources folder.");
                return;
            }
            Parent root = new FXMLLoader(resource).load();
            Scene scene = btnSaveOrder.getScene();
            ScreenTransition.show(scene, root);
        } catch (IOException | RuntimeException e) {
            e.printStackTrace();
            error("Could not open " + fxml + ":\n" + rootCause(e));
        }
    }

    private String rootCause(Throwable t) {
        while (t.getCause() != null) {
            t = t.getCause();
        }
        return t.toString();
    }

    // =====================================================================
    // Dialogs
    // =====================================================================

    /** Custom success popup (SUCCESSDIALOG.fxml). */
    private void success(String title, String msg) {
        SuccessDialogController.show(currentStage(), title, msg);
    }

    private void warn(String msg)  { show(Alert.AlertType.WARNING, "Check your input", msg); }
    private void error(String msg) { show(Alert.AlertType.ERROR, "Error", msg); }

    private void show(Alert.AlertType type, String title, String msg) {
        Alert alert = new Alert(type);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(msg);
        alert.initOwner(btnSaveOrder.getScene().getWindow());
        alert.showAndWait();
    }
}