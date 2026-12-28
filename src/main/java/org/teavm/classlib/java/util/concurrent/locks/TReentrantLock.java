package org.teavm.classlib.java.util.concurrent.locks;

/** {@code ReentrantLock}, which TeaVM lacks. Wasm has one thread, so it only counts its holds. */
public class TReentrantLock {
  private int holds;

  /** Creates an unlocked lock. */
  public TReentrantLock() {}

  /** As in the JDK. */
  public void lock() {
    holds++;
  }

  /** As in the JDK. */
  public void lockInterruptibly() {
    lock();
  }

  /**
   * As in the JDK.
   *
   * @return the result
   */
  public boolean tryLock() {
    lock();
    return true;
  }

  /**
   * As in the JDK.
   *
   * @param time the time argument
   * @param unit the unit argument
   * @return the result
   */
  public boolean tryLock(long time, java.util.concurrent.TimeUnit unit) {
    return tryLock();
  }

  /** As in the JDK. */
  public void unlock() {
    holds--;
  }

  /**
   * As in the JDK.
   *
   * @return the result
   */
  public boolean isLocked() {
    return holds > 0;
  }

  /**
   * As in the JDK.
   *
   * @return the result
   */
  public boolean isHeldByCurrentThread() {
    return holds > 0;
  }
}
