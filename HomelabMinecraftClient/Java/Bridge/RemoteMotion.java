public final class RemoteMotion {
    private RemoteMotion() {}
    public static native boolean step(double[] pose, int positionSteps, int headSteps);
}
