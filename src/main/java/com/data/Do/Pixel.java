package com.data.Do;

import lombok.Data;

@Data
public class Pixel {
    int x, y;
    double density = 0;
    int weight = 1;
    double rangeSquare;
    double px;
    double py;
    int pSize = 0;

    public Pixel(int x, int y) {
        this.x = x;
        this.y = y;
    }
    public synchronized void addDensity(double delta) {
        this.density += delta;
    }
}
