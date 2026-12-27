package dev.javareed.fork.generation;

final class Progress {
    private final boolean[] done;
    private long saved;
    private long next;

    Progress(long start, int window) {
        next = saved = start;
        done = new boolean[window];
    }

    long saved() {
        return saved;
    }

    long next() {
        return next;
    }

    boolean hasRoom() {
        return next - saved < done.length;
    }

    long claim() {
        if (!hasRoom()) throw new IllegalStateException("Window full");
        return next++;
    }

    void finish(long index) {
        if (index < saved || index >= next || done[slot(index)])
            throw new IllegalStateException("Unexpected completion " + index);
        done[slot(index)] = true;
        // never checkpoint past a chunk that's still loading
        while (saved < next && done[slot(saved)]) {
            done[slot(saved)] = false;
            saved++;
        }
    }

    private int slot(long index) {
        return (int) (index % done.length);
    }
}
