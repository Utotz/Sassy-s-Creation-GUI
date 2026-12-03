package com.sassyscreation.sassyscreationgui.controllers;


import com.sassyscreation.sassyscreationgui.dao.OrderDAO;
import com.sassyscreation.sassyscreationgui.model.Order;
import javafx.application.Platform;
import java.sql.SQLException;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.net.URL;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.ResourceBundle;

public class OrdersController implements Initializable {

    /** Folder (inside resources) where all the FXML files live. */
    private static final String FXML_PATH = "/com/sassyscreation/sassyscreationgui/";

    private static final DateTimeFormatter CARD_DATE = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH);

    // ---- sidebar (set by <fx:include fx:id="sidebar"> in ORDERS.fxml) ----
    @FXML private SidebarController sidebarController;

    // ---- header buttons ----
    @FXML private Button btnExportOrders;
    @FXML private Button btnAddOrder;

    // ---- status chips ----
    @FXML private ToggleGroup tgOrderStatus;
    @FXML private ToggleButton chipOrdAll;
    @FXML private ToggleButton chipOrdPending;
    @FXML private ToggleButton chipOrdDone;
    @FXML private ToggleButton chipOrdCancelled;
    @FXML private Label lblChipAllCount;
    @FXML private Label lblChipPendingCount;
    @FXML private Label lblChipDoneCount;
    @FXML private Label lblChipCancelledCount;

    // ---- search (old combo box is hidden in the FXML but kept so the id still resolves) ----
    @FXML private TextField tfOrderSearch;
    @FXML private ComboBox<String> cbStatusFilter;

    // ---- summary bar (hidden in the FXML, still updated) ----
    @FXML private Label lblOrderTotal;
    @FXML private Label lblStatusCounts;

    // ---- order cards ----
    @FXML private ScrollPane spOrderCards;
    @FXML private GridPane gpOrderCards;

    // ---- hidden table (kept for compatibility) ----
    @FXML private TableView<Map<String, Object>> tvOrders;
    @FXML private TableColumn<Map<String, Object>, Object> colOrderId;
    @FXML private TableColumn<Map<String, Object>, Object> colFb;
    @FXML private TableColumn<Map<String, Object>, Object> colProduct;
    @FXML private TableColumn<Map<String, Object>, Object> colColor;
    @FXML private TableColumn<Map<String, Object>, Object> colPrice;
    @FXML private TableColumn<Map<String, Object>, Object> colType;
    @FXML private TableColumn<Map<String, Object>, Object> colDate;
    @FXML private TableColumn<Map<String, Object>, Object> colStatus;
    @FXML private TableColumn<Map<String, Object>, Object> colActions;

    private final ObservableList<Map<String, Object>> allOrders = FXCollections.observableArrayList();
    private FilteredList<Map<String, Object>> filteredOrders;
    private final OrderDAO orderDAO = new OrderDAO();

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        sidebarController.setActive("orders");

        loadOrders();
        setUpTable();      // creates filteredOrders
        setUpFilters();
        refreshCards();
        updateSummary();
    }

    // =====================================================================
    //  Data
    // =====================================================================

    // =====================================================================
    //  LOGIC RESPONSIBLE FOR LOADING THE ORDERS FROM THE DATABASE
    //  OrderDAO.getAllOrders() gives Order objects (newest first); each one becomes the row
    //  map the screen already uses. "price" shows the order TOTAL (quantity x unit price),
    //  because a customizable order can have quantity > 1.
    //  If the database fails, the screen stays empty and the error appears AFTER the screen
    //  is attached to its window (Platform.runLater), because showError needs the window.
    // =====================================================================

    private void loadOrders() {
        allOrders.clear();
        try {
            for (Order o : orderDAO.getAllOrders()) {
                allOrders.add(order(
                        o.getOrderId(),
                        o.getCustomerName(),
                        o.getProductName(),
                        o.getColor(),
                        o.getTotal().doubleValue(),
                        o.getArrangement(),
                        o.getScheduleDate().toString(),
                        o.getStatus()));
            }
        } catch (SQLException e) {
            e.printStackTrace();
            Platform.runLater(() -> showError("Could not load orders", rootCause(e)));
        }
    }   // loadOrders ends here

    private Map<String, Object> order(int id, String customer, String product, String color,
                                      double price, String type, String date, String status) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", id);
        m.put("fb", customer);
        m.put("product", product);
        m.put("color", color);
        m.put("price", price);
        m.put("type", type);
        m.put("date", date);
        m.put("status", status);
        m.put("actions", "actions");
        return m;
    }

    // =====================================================================
    //  Hidden table setup (kept so the pipeline and fx:ids still work)
    // =====================================================================

    private void setUpTable() {
        colPrice.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Object item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : peso(item));
            }
        });

        colStatus.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Object item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    setText(null);
                } else {
                    Label badge = new Label(item.toString());
                    badge.getStyleClass().add("badge-" + item.toString().toLowerCase());
                    setGraphic(badge);
                    setText(null);
                }
            }
        });

        colActions.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(Object item, boolean empty) {
                super.updateItem(item, empty);
                Map<String, Object> row = getTableRow() == null ? null : getTableRow().getItem();
                if (empty || row == null) {
                    setGraphic(null);
                    return;
                }
                Button view = iconButton("ico-view", "View details", "btn-icon");
                view.setOnAction(e -> showOrderDetails(row));

                Button edit = iconButton("ico-edit", "Edit", "btn-icon", "btn-edit");
                edit.setText("Edit");
                edit.setOnAction(e -> openAddOrder(row));

                Button delete = iconButton("ico-delete", "Delete", "btn-icon", "btn-icon-danger");
                delete.setOnAction(e -> deleteOrder(row));

                HBox box = new HBox(10, view, edit, delete);
                box.setAlignment(Pos.CENTER_LEFT);
                setGraphic(box);
            }
        });

        filteredOrders = new FilteredList<>(allOrders, o -> true);
        SortedList<Map<String, Object>> sorted = new SortedList<>(filteredOrders);
        sorted.comparatorProperty().bind(tvOrders.comparatorProperty());
        tvOrders.setItems(sorted);
    }

    // =====================================================================
    //  Filters (chips + search)
    // =====================================================================

    private void setUpFilters() {
        // Never allow "no chip selected" - clicking the active chip keeps it selected.
        tgOrderStatus.selectedToggleProperty().addListener((obs, oldT, newT) -> {
            if (newT == null) {
                if (oldT != null) {
                    oldT.setSelected(true);
                }
                return;
            }
            applyFilters();
        });

        tfOrderSearch.textProperty().addListener((obs, o, n) -> applyFilters());
    }

    /** Status of the selected chip, or null for "All". */
    private String selectedStatus() {
        Toggle t = tgOrderStatus.getSelectedToggle();
        if (t == chipOrdPending) return "Pending";
        if (t == chipOrdDone) return "Done";
        if (t == chipOrdCancelled) return "Cancelled";
        return null;
    }

    private void applyFilters() {
        String text = tfOrderSearch.getText() == null ? "" : tfOrderSearch.getText().trim();
        String status = selectedStatus();

        // =================================================================
        //  SQL LIKE SEARCH: the database finds the matching orders (searchOrders),
        //  and we keep only the rows whose id it returned.
        // =================================================================
        Set<Integer> foundIds = new HashSet<>();
        if (!text.isEmpty()) {
            try {
                for (Order found : orderDAO.searchOrders(text)) {
                    foundIds.add(found.getOrderId());
                }
            } catch (SQLException e) {
                e.printStackTrace();
            }
        }

        filteredOrders.setPredicate(o -> {
            boolean matchesStatus = status == null || status.equals(o.get("status"));
            boolean matchesText = text.isEmpty() || foundIds.contains((Integer) o.get("id"));
            return matchesStatus && matchesText;
        });

        refreshCards();
    }

    // =====================================================================
    //  Order cards
    // =====================================================================

    /** Rebuilds the card grid from the currently filtered orders. */
    private void refreshCards() {
        gpOrderCards.getChildren().clear();

        if (filteredOrders.isEmpty()) {
            Label empty = new Label("No orders found");
            empty.getStyleClass().add("page-sub");
            GridPane.setColumnSpan(empty, 2);
            gpOrderCards.add(empty, 0, 0);
            return;
        }

        int i = 0;
        for (Map<String, Object> o : filteredOrders) {
            VBox card = buildCard(o);
            GridPane.setHgrow(card, Priority.ALWAYS);
            gpOrderCards.add(card, i % 2, i / 2);
            i++;
        }
    }

    private VBox buildCard(Map<String, Object> o) {
        String customer = String.valueOf(o.get("fb"));
        String status = String.valueOf(o.get("status"));

        // header: avatar, customer + order no, status badge
        Label avatar = new Label(initials(customer));
        avatar.getStyleClass().add("order-avatar");

        Label cust = new Label(customer);
        cust.getStyleClass().add("order-cust");
        Label orderNo = new Label("Order #" + o.get("id"));
        orderNo.getStyleClass().add("page-sub");
        VBox names = new VBox(cust, orderNo);
        HBox.setHgrow(names, Priority.ALWAYS);

        Label badge = new Label(status);
        badge.getStyleClass().add("badge-" + status.toLowerCase());

        ContextMenu menu = new ContextMenu();
        for (String s : new String[]{"Pending", "Done", "Cancelled"}) {
            if (!s.equals(status)) {
                MenuItem item = new MenuItem("Mark as " + s);
                item.setOnAction(e -> changeStatus(o, s));
                menu.getItems().add(item);
            }
        }
        badge.setStyle("-fx-cursor: hand;");
        badge.setOnMouseClicked(e -> menu.show(badge, e.getScreenX(), e.getScreenY()));

        HBox header = new HBox(12, avatar, names, badge);
        header.setAlignment(Pos.CENTER_LEFT);

        Region line = new Region();
        line.getStyleClass().add("dash-line");

        // product + colour
        Label product = new Label(String.valueOf(o.get("product")));
        product.getStyleClass().add("order-product");
        product.setWrapText(true);
        Label color = new Label(String.valueOf(o.get("color")));
        color.getStyleClass().add("page-sub");
        VBox productBox = new VBox(2, product, color);

        // type / date and price
        Label typeDate = new Label(o.get("type") + " \u00B7 " + prettyDate(String.valueOf(o.get("date"))));
        typeDate.getStyleClass().add("page-sub");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Label price = new Label(peso(o.get("price")));
        price.getStyleClass().add("order-price");
        HBox meta = new HBox(typeDate, spacer, price);
        meta.setAlignment(Pos.CENTER_LEFT);

        // actions
        Button view = cardButton("ico-view", "View", "View details", "btn-ghost", "order-btn");
        view.setOnAction(e -> showOrderDetails(o));

        Button edit = cardButton("ico-edit", "Edit", "Edit", "btn-ghost", "order-btn", "order-btn-edit");
        edit.setOnAction(e -> openAddOrder(o));

        Button delete = cardButton("ico-delete", null, "Delete", "btn-ghost", "order-btn", "order-btn-del");
        delete.setOnAction(e -> deleteOrder(o));

        HBox actions = new HBox(8, view, edit, delete);
        actions.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(10, header, line, productBox, meta, actions);
        card.getStyleClass().add("order-card");
        card.setUserData(status);
        card.setMaxWidth(Double.MAX_VALUE);
        return card;
    }

    private Button cardButton(String icon, String text, String tooltip, String... styleClasses) {
        Button b = new Button();
        if (text != null) b.setText(text);
        b.setFocusTraversable(false);
        b.setMnemonicParsing(false);
        b.getStyleClass().addAll(styleClasses);
        Region graphic = new Region();
        graphic.getStyleClass().addAll("ico", icon);
        b.setGraphic(graphic);
        b.setTooltip(new Tooltip(tooltip));
        return b;
    }

    private Button iconButton(String icon, String tooltip, String... styleClasses) {
        return cardButton(icon, null, tooltip, styleClasses);
    }

    private String initials(String name) {
        String[] parts = name.trim().split("[._\\s]+");
        String s;
        if (parts.length >= 2 && !parts[0].isEmpty() && !parts[1].isEmpty()) {
            s = "" + parts[0].charAt(0) + parts[1].charAt(0);
        } else {
            String p = parts[0];
            s = p.length() >= 2 ? p.substring(0, 2) : p;
        }
        return s.toUpperCase();
    }

    private String prettyDate(String iso) {
        try {
            return LocalDate.parse(iso).format(CARD_DATE);
        } catch (Exception e) {
            return iso;
        }
    }

    private String peso(Object amount) {
        return String.format("\u20B1%,.2f", ((Number) amount).doubleValue());
    }

    // =====================================================================
    //  Summary (chip counts, sidebar badge, hidden footer labels)
    // =====================================================================

    private void updateSummary() {
        long pending = countStatus("Pending");
        long done = countStatus("Done");
        long cancelled = countStatus("Cancelled");

        lblChipAllCount.setText(String.valueOf(allOrders.size()));
        lblChipPendingCount.setText(String.valueOf(pending));
        lblChipDoneCount.setText(String.valueOf(done));
        lblChipCancelledCount.setText(String.valueOf(cancelled));

        lblOrderTotal.setText("Total Orders: " + allOrders.size());
        lblStatusCounts.setText("Pending " + pending + "  \u00B7  Done " + done + "  \u00B7  Cancelled " + cancelled);

        sidebarController.setOrdersBadge((int) pending);
    }

    private long countStatus(String status) {
        return allOrders.stream().filter(o -> status.equals(o.get("status"))).count();
    }

    // =====================================================================
    //  Row / card actions
    // =====================================================================

    private void showOrderDetails(Map<String, Object> o) {
        boolean edit = OrderDetailsController.show(
                currentStage(),
                o.get("id"),
                String.valueOf(o.get("fb")),
                String.valueOf(o.get("product")),
                String.valueOf(o.get("color")),
                String.valueOf(o.get("type")),
                peso(o.get("price")),
                String.valueOf(o.get("date")),
                String.valueOf(o.get("status")));

        if (edit) {
            openAddOrder(o);
        }
    }

    private void openAddOrder(Map<String, Object> o) {
        // ADDORDER.fxml is a full page; load it, then hand it the order to edit
        try {
            Order selected = null;
            for (Order order : orderDAO.getAllOrders()) {
                if (order.getOrderId() == (Integer) o.get("id")) {
                    selected = order;
                }
            }
            if (selected == null) {
                showError("Order not found", "It may have been deleted.");
                return;
            }

            FXMLLoader loader = new FXMLLoader(getClass().getResource(FXML_PATH + "ADDORDER.fxml"));
            Parent root = loader.load();
            AddOrderController form = loader.getController();
            form.editOrder(selected);

            Stage stage = currentStage();
            ScreenTransition.show(stage.getScene(), root);
            stage.setTitle("Sassy's Creation - Edit order");
        } catch (Exception e) {
            e.printStackTrace();
            showError("Could not open Edit order", rootCause(e));
        }
    }


    private void changeStatus(Map<String, Object> o, String newStatus) {
        boolean confirmed = StatusConfirmController.show(
                currentStage(),
                o.get("id"),
                String.valueOf(o.get("fb")),
                String.valueOf(o.get("product")),
                String.valueOf(o.get("status")),
                newStatus);

        if (!confirmed) {
            return;
        }

        try {
            orderDAO.updateOrderStatus((Integer) o.get("id"), newStatus);
        } catch (SQLException e) {
            showError("Could not change the status", e.getMessage());
            return;
        }
        loadOrders();
        applyFilters();
        updateSummary();
    } // change status ends here

    private void deleteOrder(Map<String, Object> o) {
        boolean confirmed = DeleteOrderController.show(
                currentStage(),
                o.get("id"),
                String.valueOf(o.get("fb")),
                String.valueOf(o.get("product")),
                peso(o.get("price")),
                String.valueOf(o.get("status")));

        if (!confirmed) {
            return;
        }

        try {
            orderDAO.deleteOrder((Integer) o.get("id"));
        } catch (SQLException e) {
            showError("Could not delete the order", rootCause(e));
            return;
        }
        allOrders.remove(o);
        refreshCards();
        updateSummary();
    }

    // =====================================================================
    //  Header buttons
    // =====================================================================

    @FXML
    private void handleOpenAddOrder() {
        switchScreen("ADDORDER.fxml", "New order");
    }

    @FXML
    private void handleOpenExport() {
        Optional<ExportDialogController.ExportOptions> choice =
                ExportDialogController.show(currentStage(), "Orders", true);
        if (choice.isEmpty()) {
            return;
        }
        ExportDialogController.ExportOptions opts = choice.get();

        List<List<String>> rows = new ArrayList<>();
        for (Map<String, Object> o : allOrders) {
            String status = String.valueOf(o.get("status"));
            if (!opts.includeCancelled && "Cancelled".equals(status)) continue;
            if (!opts.inRange(String.valueOf(o.get("date")))) continue;

            rows.add(List.of(
                    String.valueOf(o.get("id")),
                    String.valueOf(o.get("fb")),
                    String.valueOf(o.get("product")),
                    String.valueOf(o.get("color")),
                    String.format("%.2f", ((Number) o.get("price")).doubleValue()),
                    String.valueOf(o.get("type")),
                    String.valueOf(o.get("date")),
                    status));
        }

        ExportDialogController.export(currentStage(), opts, "orders",
                List.of("Order #", "Customer", "Product", "Color", "Price (PHP)", "Type", "Date", "Status"),
                rows);
    }

    // =====================================================================
    //  Helpers
    // =====================================================================

    private Stage currentStage() {
        return (Stage) tfOrderSearch.getScene().getWindow();
    }

    /** Replaces the content of the current window with another FXML screen. */
    private void switchScreen(String fxmlName, String title) {
        try {
            URL resource = getClass().getResource(FXML_PATH + fxmlName);
            if (resource == null) {
                showError("Screen not found", fxmlName + " could not be found in the resources folder.");
                return;
            }
            Parent root = new FXMLLoader(resource).load();
            Stage stage = currentStage();
            ScreenTransition.show(stage.getScene(), root);
            stage.setTitle("Sassy's Creation - " + title);
        } catch (Exception e) {
            e.printStackTrace();
            showError("Could not open " + title, rootCause(e));
        }
    }

    private String rootCause(Throwable t) {
        while (t.getCause() != null) {
            t = t.getCause();
        }
        return t.toString();
    }

    private void showError(String header, String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.initOwner(currentStage());
        alert.setTitle("Error");
        alert.setHeaderText(header);
        alert.setContentText(message == null ? "Unknown error. Check the console for details." : message);
        alert.showAndWait();
    }
}