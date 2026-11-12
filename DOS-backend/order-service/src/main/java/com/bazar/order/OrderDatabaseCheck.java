package com.bazar.order;

import java.sql.SQLException;

/**
 * Manually checks order insertion and generated order IDs.
 * This check inserts test orders into the actual SQLite database.
 */
public class OrderDatabaseCheck {

    /**
     * Initializes the database and inserts two test orders.
     *
     * @param args command-line arguments; not used
     * @throws SQLException if a database operation fails
     */
    public static void main(String[] args) throws SQLException {

        OrderDatabase.initialize();

        long firstOrderId = OrderDatabase.saveOrder(2);
        System.out.println("First order ID: " + firstOrderId);

        long secondOrderId = OrderDatabase.saveOrder(1);
        System.out.println("Second order ID: " + secondOrderId);

        System.out.println("Order database check completed!");
    }
}
