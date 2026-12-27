package dev.javareed.fork.stream;

final class Motion {
    private double x = Double.NaN;
    private double z;
    private double dx, dz;
    private int steps;

    boolean walk(double x, double z) {
        double oldX = dx;
        double oldZ = dz;
        move(x, z);
        double distanceSquared = dx * dx + dz * dz;
        if (!(distanceSquared >= .16 && distanceSquared <= 16)) {
            steps = 0;
            return false;
        }
        double dot = dx * oldX + dz * oldZ;
        boolean straight =
                dot > 0 && dot * dot >= .75 * distanceSquared * (oldX * oldX + oldZ * oldZ);
        steps = straight ? Math.min(steps + 1, 3) : 1;
        return steps == 3;
    }

    boolean glide(double x, double z) {
        steps = 0;
        move(x, z);
        double speedSquared = vx() * vx() + vz() * vz();
        return speedSquared >= .36 && speedSquared <= 100;
    }

    private void move(double x, double z) {
        dx = x - this.x;
        dz = z - this.z;
        this.x = x;
        this.z = z;
    }

    double vx() {
        return dx / 4;
    }

    double vz() {
        return dz / 4;
    }
}
