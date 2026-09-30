package com.rae.crowns;

public class Constants {
    public static float barnNa                   = 6.02E-5f; // multiplication of a surface of 1 barn and 1 mole ( so that you don't use huge power of ten for nothing )
    public static float barn                     = 1e-28f;
    public static double Na                       = 6.02214076e23;
    public static float fissionEnergy            = (float) (200.0f * 1.6f * 1E-7);// J / millions of fission
    public static float realismCoefficient       = 1;//5e7f;
    public static float whatSU                   = 390.0f;
    public static float neutronFluxMultiplicator = 1;
    public static int   maxLight                 = 15728880;
}