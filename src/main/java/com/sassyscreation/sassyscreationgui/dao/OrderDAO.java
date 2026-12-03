package com.sassyscreation.sassyscreationgui.dao;

import com.sassyscreation.sassyscreationgui.db.DBConnection;
import com.sassyscreation.sassyscreationgui.model.Order;
import java.time.LocalDate;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.sql.Statement;

public class OrderDAO {

    /** The SELECT and JOIN shared by the order lists; each method adds its own WHERE / ORDER BY. */
    private static final String ORDER_SELECT = "SELECT o.order_id, o.customer_name, o.product_id, p.name, o.color, "
            + "o.custom_description, o.quantity, o.unit_price, o.arrangement, "
            + "o.schedule_date, o.status "
            + "FROM orders o "
            + "JOIN products p ON p.product_id = o.product_id ";

    // =====================================================================
    //  LOGIC: READ ALL ORDERS
    //  JOINs products to get each product's name. ORDER BY schedule_date DESC, order_id DESC
    //  so the newest scheduled order is first and same-day orders keep a stable order.
    //  READ-ONLY: this method changes nothing in the database.
    // =====================================================================

    public List<Order> getAllOrders() throws SQLException {
        String sql = ORDER_SELECT + "ORDER BY o.schedule_date DESC, o.order_id DESC";
        List<Order> orders = new ArrayList<>();

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                orders.add(mapOrder(rs));
            }
        }
        return orders;
    }   // getAllOrders ends here

    // =====================================================================
    //  LOGIC RESPONSIBLE FOR THE COMPLETED ORDERS LIST
    //  Same SELECT as getAllOrders, but only status = 'Done'. This is a query on the
    //  orders table, not a separate table (decision L38). READ-ONLY.
    // =====================================================================

    public List<Order> getCompletedOrders() throws SQLException {
        String sql = ORDER_SELECT + "WHERE o.status = ? "
                + "ORDER BY o.schedule_date DESC, o.order_id DESC";
        List<Order> orders = new ArrayList<>();

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, "Done");
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    orders.add(mapOrder(rs));
                }
            }
        }
        return orders;
    }   // getCompletedOrders ends here

    // =====================================================================
    //  LOGIC: SEARCH ORDERS (SQL LIKE + JOIN)
    //  Finds orders whose customer name OR product name contains the keyword.
    //  The product name comes from the JOIN with products (see ORDER_SELECT).
    //  The % signs are added to the VALUE, so the keyword still goes in through a ?.
    //  READ-ONLY.
    // =====================================================================

    public List<Order> searchOrders(String keyword) throws SQLException {
        String sql = ORDER_SELECT
                + "WHERE o.customer_name LIKE ? OR p.name LIKE ? "
                + "ORDER BY o.schedule_date DESC, o.order_id DESC";
        List<Order> orders = new ArrayList<>();

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            String pattern = "%" + keyword + "%";
            ps.setString(1, pattern);
            ps.setString(2, pattern);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    orders.add(mapOrder(rs));
                }
            }
        }
        return orders;
    }   // searchOrders ends here

    // =====================================================================
    //  LOGIC RESPONSIBLE FOR THE COMPLETED ORDERS REVENUE
    //  SUM(quantity * unit_price) over Done orders only. COALESCE turns "no Done orders"
    //  (SUM = NULL) into 0. An order counts on its schedule_date (decision L39).
    //  READ-ONLY.
    // =====================================================================

    public BigDecimal getCompletedRevenue() throws SQLException {
        String sql = "SELECT COALESCE(SUM(quantity * unit_price), 0) AS revenue "
                + "FROM orders WHERE status = ?";

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, "Done");
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getBigDecimal("revenue");
                }
            }
        }
        return BigDecimal.ZERO;
    }   // getCompletedRevenue ends here

    // =====================================================================
    //  LOGIC RESPONSIBLE FOR THE DONE / PENDING / CANCELLED SUMMARY
    //  COUNT(*) ... GROUP BY status gives one row per status that has orders. A status with
    //  no orders returns no row, so the map starts at 0 for all three and the query result
    //  overwrites them. LinkedHashMap keeps the order Pending, Done, Cancelled. READ-ONLY.
    // =====================================================================

    public Map<String, Integer> getStatusSummary() throws SQLException {
        String sql = "SELECT status, COUNT(*) AS total FROM orders GROUP BY status";
        Map<String, Integer> summary = new LinkedHashMap<>();
        summary.put("Pending", 0);
        summary.put("Done", 0);
        summary.put("Cancelled", 0);

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                summary.put(rs.getString("status"), rs.getInt("total"));
            }
        }
        return summary;
    }   // getStatusSummary ends here

    // =====================================================================
    //  LOGIC RESPONSIBLE FOR THE STATUS SUMMARY OF ONE YEAR
    //  Counts orders by status, using schedule_date. READ-ONLY.
    // =====================================================================

    public Map<String, Integer> getStatusSummary(int year) throws SQLException {
        String sql = "SELECT status, COUNT(*) AS total FROM orders "
                + "WHERE schedule_date >= ? AND schedule_date < ? "
                + "GROUP BY status";
        Map<String, Integer> summary = new LinkedHashMap<>();
        summary.put("Pending", 0);
        summary.put("Done", 0);
        summary.put("Cancelled", 0);

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setDate(1, java.sql.Date.valueOf(LocalDate.of(year, 1, 1)));
            ps.setDate(2, java.sql.Date.valueOf(LocalDate.of(year + 1, 1, 1)));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    summary.put(rs.getString("status"), rs.getInt("total"));
                }
            }
        }
        return summary;
    }   // getStatusSummary(year) ends here


    // =====================================================================
    //  LOGIC RESPONSIBLE FOR ADDING AN ORDER (TRANSACTION)
    //  ONE connection, autocommit off, all-or-nothing (same pattern as insertSale):
    //    1. SELECT is_customizable for an active product (no row = error)
    //    2. regular product: quantity is forced to 1 and stock is deducted by 1,
    //       unless the order is created as Cancelled; 0 rows updated = out of stock
    //       customizable product: quantity is kept, stock is NOT touched
    //    3. INSERT INTO orders
    //    4. commit() - or rollback() on any SQLException
    // =====================================================================

    public int insertOrder(String customerName, int productId, String color, int quantity,
                           BigDecimal unitPrice, String arrangement, LocalDate scheduleDate,
                           String status) throws SQLException {
        String findSql = "SELECT is_customizable FROM products WHERE product_id = ? AND is_active = 1";
        String deductSql = "UPDATE products SET stock_quantity = stock_quantity - ? "
                + "WHERE product_id = ? AND stock_quantity >= ?";
        String insertSql = "INSERT INTO orders (customer_name, product_id, color, quantity, "
                + "unit_price, arrangement, schedule_date, status) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";

        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);          // start the transaction
            try {
                boolean customizable;
                try (PreparedStatement ps = conn.prepareStatement(findSql)) {
                    ps.setInt(1, productId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new SQLException("Product not found or no longer available.");
                        }
                        customizable = rs.getBoolean("is_customizable");
                    }
                }

                if (quantity < 1) {
                    throw new SQLException("Quantity must be at least 1.");
                }
                if (!customizable && !"Cancelled".equals(status)) {
                    try (PreparedStatement ps = conn.prepareStatement(deductSql)) {
                        ps.setInt(1, quantity);
                        ps.setInt(2, productId);
                        ps.setInt(3, quantity);
                        if (ps.executeUpdate() == 0) {
                            throw new SQLException("Not enough stock for this order.");
                        }
                    }
                }
                int finalQuantity = quantity;

                int newOrderId;
                try (PreparedStatement ps = conn.prepareStatement(insertSql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, customerName);
                    ps.setInt(2, productId);
                    ps.setString(3, color);
                    ps.setInt(4, finalQuantity);
                    ps.setBigDecimal(5, unitPrice);
                    ps.setString(6, arrangement);
                    ps.setDate(7, java.sql.Date.valueOf(scheduleDate));
                    ps.setString(8, status);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        keys.next();
                        newOrderId = keys.getInt(1);
                    }
                }

                conn.commit();                  // stock change and order row become permanent together
                return newOrderId;
            } catch (SQLException e) {
                conn.rollback();                // undo the stock change if anything failed
                throw e;
            }
        }
    }   // insertOrder ends here

    // =====================================================================
    //  LOGIC RESPONSIBLE FOR DELETING AN ORDER AND GIVING THE STOCK BACK (TRANSACTION)
    //  Mirror of insertOrder: ONE connection, autocommit off, all-or-nothing.
    //    1. SELECT product_id, quantity, status, is_customizable for this order (no row = error)
    //    2. regular product and status not Cancelled: stock + quantity
    //       (customizable never took stock; a Cancelled order has none to give back)
    //    3. DELETE FROM orders WHERE order_id = ?
    //    4. commit() - or rollback() on any SQLException
    // =====================================================================

    public void deleteOrder(int orderId) throws SQLException {
        String findSql = "SELECT o.product_id, o.quantity, o.status, p.is_customizable "
                + "FROM orders o JOIN products p ON p.product_id = o.product_id "
                + "WHERE o.order_id = ?";
        String restoreSql = "UPDATE products SET stock_quantity = stock_quantity + ? "
                + "WHERE product_id = ?";
        String deleteSql = "DELETE FROM orders WHERE order_id = ?";

        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);          // start the transaction
            try {
                int productId;
                int quantity;
                boolean givesStockBack;
                try (PreparedStatement ps = conn.prepareStatement(findSql)) {
                    ps.setInt(1, orderId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new SQLException("Order not found. It may already have been deleted.");
                        }
                        productId = rs.getInt("product_id");
                        quantity = rs.getInt("quantity");
                        givesStockBack = !rs.getBoolean("is_customizable")
                                && !"Cancelled".equals(rs.getString("status"));
                    }
                }

                if (givesStockBack) {
                    try (PreparedStatement ps = conn.prepareStatement(restoreSql)) {
                        ps.setInt(1, quantity);
                        ps.setInt(2, productId);
                        ps.executeUpdate();
                    }
                }

                try (PreparedStatement ps = conn.prepareStatement(deleteSql)) {
                    ps.setInt(1, orderId);
                    if (ps.executeUpdate() == 0) {
                        throw new SQLException("Order not found. It may already have been deleted.");
                    }
                }

                conn.commit();                  // stock and order row change together
            } catch (SQLException e) {
                conn.rollback();                // nothing changes if anything failed
                throw e;
            }
        }
    }   // deleteOrder ends here

    // =====================================================================
    //  LOGIC RESPONSIBLE FOR CHANGING AN ORDER'S STATUS AND KEEPING THE STOCK CORRECT (TRANSACTION)
    //  Mirror of insertOrder / deleteOrder: ONE connection, autocommit off, all-or-nothing.
    //  Rule: Pending and Done both HOLD stock. A Cancelled order holds none.
    //    1. SELECT product_id, quantity, status, is_customizable for this order (no row = error)
    //    2. same status as now = refused
    //    3. regular product only (a made-to-order product never touches stock):
    //         Pending or Done -> Cancelled : stock + quantity   (the stock comes back)
    //         Cancelled -> Pending or Done : stock - quantity   (guarded: 0 rows = not enough stock)
    //         Pending <-> Done             : no stock change
    //    4. UPDATE orders SET status = ? WHERE order_id = ?
    //    5. commit() - or rollback() on any SQLException
    // =====================================================================

    public void updateOrderStatus(int orderId, String newStatus) throws SQLException {
        if (!"Pending".equals(newStatus) && !"Done".equals(newStatus) && !"Cancelled".equals(newStatus)) {
            throw new SQLException("Unknown status: " + newStatus);
        }

        String findSql = "SELECT o.product_id, o.quantity, o.status, p.is_customizable "
                + "FROM orders o JOIN products p ON p.product_id = o.product_id "
                + "WHERE o.order_id = ?";
        String restoreSql = "UPDATE products SET stock_quantity = stock_quantity + ? "
                + "WHERE product_id = ?";
        String takeSql = "UPDATE products SET stock_quantity = stock_quantity - ? "
                + "WHERE product_id = ? AND stock_quantity >= ?";
        String updateSql = "UPDATE orders SET status = ? WHERE order_id = ?";

        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);          // start the transaction
            try {
                int productId;
                int quantity;
                String oldStatus;
                boolean regular;
                try (PreparedStatement ps = conn.prepareStatement(findSql)) {
                    ps.setInt(1, orderId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new SQLException("Order not found. It may have been deleted.");
                        }
                        productId = rs.getInt("product_id");
                        quantity = rs.getInt("quantity");
                        oldStatus = rs.getString("status");
                        regular = !rs.getBoolean("is_customizable");
                    }
                }

                if (oldStatus.equals(newStatus)) {
                    throw new SQLException("The order is already " + newStatus + ".");
                }

                if (regular) {
                    boolean heldBefore = !"Cancelled".equals(oldStatus);
                    boolean holdsNow = !"Cancelled".equals(newStatus);
                    if (heldBefore && !holdsNow) {
                        // the order is given up: its stock comes back
                        try (PreparedStatement ps = conn.prepareStatement(restoreSql)) {
                            ps.setInt(1, quantity);
                            ps.setInt(2, productId);
                            ps.executeUpdate();
                        }
                    } else if (!heldBefore && holdsNow) {
                        // a cancelled order is brought back: it needs its stock again
                        try (PreparedStatement ps = conn.prepareStatement(takeSql)) {
                            ps.setInt(1, quantity);
                            ps.setInt(2, productId);
                            ps.setInt(3, quantity);
                            if (ps.executeUpdate() == 0) {
                                throw new SQLException("Not enough stock to bring this order back.");
                            }
                        }
                    }
                }

                try (PreparedStatement ps = conn.prepareStatement(updateSql)) {
                    ps.setString(1, newStatus);
                    ps.setInt(2, orderId);
                    if (ps.executeUpdate() == 0) {
                        throw new SQLException("Order not found. It may have been deleted.");
                    }
                }

                conn.commit();                  // stock and status change together
            } catch (SQLException e) {
                conn.rollback();                // nothing changes if anything failed
                throw e;
            }
        }
    }   // updateOrderStatus ends here

    // =====================================================================
    //  LOGIC: TURN ONE DATABASE ROW INTO AN Order OBJECT
    //  Used by every method above that returns Order objects, so the column-to-field
    //  mapping exists in one place only. custom_description may be NULL (getString gives null).
    // =====================================================================


    // =====================================================================
    //  LOGIC RESPONSIBLE FOR EDITING AN ORDER AND KEEPING THE STOCK CORRECT (TRANSACTION)
    //    1. read the OLD product, quantity and status of the order
    //    2. give the old stock back (regular product, not Cancelled)
    //    3. take the new stock (regular product, not Cancelled); not enough = rollback
    //    4. UPDATE the order row, then commit()
    // =====================================================================

    public void updateOrder(int orderId, String customerName, int productId, String color,
                            int quantity, BigDecimal unitPrice, String arrangement,
                            LocalDate scheduleDate, String status) throws SQLException {
        String oldSql = "SELECT o.product_id, o.quantity, o.status, p.is_customizable "
                + "FROM orders o JOIN products p ON p.product_id = o.product_id "
                + "WHERE o.order_id = ?";
        String newSql = "SELECT is_customizable FROM products "
                + "WHERE product_id = ? AND (is_active = 1 OR product_id = ?)";
        String giveSql = "UPDATE products SET stock_quantity = stock_quantity + ? "
                + "WHERE product_id = ?";
        String takeSql = "UPDATE products SET stock_quantity = stock_quantity - ? "
                + "WHERE product_id = ? AND stock_quantity >= ?";
        String updateSql = "UPDATE orders SET customer_name = ?, product_id = ?, color = ?, "
                + "quantity = ?, unit_price = ?, arrangement = ?, schedule_date = ?, status = ? "
                + "WHERE order_id = ?";

        if (quantity < 1) {
            throw new SQLException("Quantity must be at least 1.");
        }

        try (Connection conn = DBConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                int oldProductId;
                int oldQuantity;
                boolean oldHeldStock;
                try (PreparedStatement ps = conn.prepareStatement(oldSql)) {
                    ps.setInt(1, orderId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new SQLException("Order not found. It may have been deleted.");
                        }
                        oldProductId = rs.getInt("product_id");
                        oldQuantity = rs.getInt("quantity");
                        oldHeldStock = !rs.getBoolean("is_customizable")
                                && !"Cancelled".equals(rs.getString("status"));
                    }
                }

                boolean newNeedsStock;
                try (PreparedStatement ps = conn.prepareStatement(newSql)) {
                    ps.setInt(1, productId);
                    ps.setInt(2, oldProductId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new SQLException("Product not found or no longer available.");
                        }
                        newNeedsStock = !rs.getBoolean("is_customizable")
                                && !"Cancelled".equals(status);
                    }
                }

                if (oldHeldStock) {
                    try (PreparedStatement ps = conn.prepareStatement(giveSql)) {
                        ps.setInt(1, oldQuantity);
                        ps.setInt(2, oldProductId);
                        ps.executeUpdate();
                    }
                }

                if (newNeedsStock) {
                    try (PreparedStatement ps = conn.prepareStatement(takeSql)) {
                        ps.setInt(1, quantity);
                        ps.setInt(2, productId);
                        ps.setInt(3, quantity);
                        if (ps.executeUpdate() == 0) {
                            throw new SQLException("Not enough stock for this order.");
                        }
                    }
                }

                try (PreparedStatement ps = conn.prepareStatement(updateSql)) {
                    ps.setString(1, customerName);
                    ps.setInt(2, productId);
                    ps.setString(3, color);
                    ps.setInt(4, quantity);
                    ps.setBigDecimal(5, unitPrice);
                    ps.setString(6, arrangement);
                    ps.setDate(7, java.sql.Date.valueOf(scheduleDate));
                    ps.setString(8, status);
                    ps.setInt(9, orderId);
                    ps.executeUpdate();
                }

                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        }
    }   // updateOrder ends here

    private Order mapOrder(ResultSet rs) throws SQLException {
        return new Order(
                rs.getInt("order_id"),
                rs.getString("customer_name"),
                rs.getInt("product_id"),
                rs.getString("name"),
                rs.getString("color"),
                rs.getString("custom_description"),
                rs.getInt("quantity"),
                rs.getBigDecimal("unit_price"),
                rs.getString("arrangement"),
                rs.getDate("schedule_date").toLocalDate(),
                rs.getString("status")
        );
    }   // mapOrder ends here
}