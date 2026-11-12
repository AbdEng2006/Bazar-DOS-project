package com.bazar.order;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Manually checks the number of saved orders.
 * This check reads the database without inserting new orders.
 */
public class OrderCountCheck {

    /**
     * Reads and prints the total number of saved orders.
     *
     * @param args command-line arguments; not used
     * @throws SQLException if the database query fails
     */
    public static void main(String[] args) throws SQLException {

        String sql = "SELECT COUNT(*) FROM orders";

        try (Connection connection = OrderDatabase.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {

            if (result.next()) {
                System.out.println(
                        "Total saved orders: " + result.getInt(1)
                );
            }
        }
    }
}
