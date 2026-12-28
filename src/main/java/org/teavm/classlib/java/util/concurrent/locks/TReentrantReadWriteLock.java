package org.teavm.classlib.java.util.concurrent.locks;

/** Wasm has one thread, so locking does nothing. */
public class TReentrantReadWriteLock {
  private final ReadLock read = new ReadLock();
  private final WriteLock write = new WriteLock();

  public ReadLock readLock() {
    return read;
  }

  public WriteLock writeLock() {
    return write;
  }

  public static class ReadLock {
    public void lock() {}

    public void unlock() {}
  }

  public static class WriteLock {
    public void lock() {}

    public void unlock() {}
  }
}
