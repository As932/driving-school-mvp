package com.drivingschool.model;

import lombok.*;

/**
 * Single GPS checkpoint along a Bucharest practice/exam driving route.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class RouteCheckpoint {

    private String name;
    private double lat;
    private double lng;
    private String skill;
    private String tip;
}
