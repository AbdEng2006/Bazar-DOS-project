package com.bazar.catalog;

/**
 * Contains the book ID and title returned for one search result.
 * Component names match the fields in the search API's JSON response.
 *
 * @param id the book ID
 * @param title the book title
 */
public record SearchHit(int id , String title)
{

}
