package com.bazar.catalog;

/**
 * Contains the details returned by the book info API.
 *
 * @param title the book title
 * @param price the price of one copy
 * @param quantity the number of copies currently available
 */
public record BookInfo(String title, double price, int quantity) {
}