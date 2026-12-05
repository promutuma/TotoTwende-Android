package com.eelam.tototwende.buildlogic

/**
 * The only place the application ID lives (developer notes §07.1, decision 9).
 * One app, one Play listing: parent mode and bus mode are chosen at first launch
 * (ADR-006, 5 Dec 2026), replacing the earlier .tablet / .parent pair.
 */
object TotoTwendeApp {
    const val APPLICATION_ID = "com.eelam.tototwende"
    const val NAMESPACE = "com.eelam.tototwende"
}

object TotoTwendeSdk {
    const val COMPILE = 37
    const val TARGET = 37

    /**
     * Android 8 for the whole app: wide reach on low-end phones in parent mode.
     * Bus mode refuses devices below Android 10 at its approved-device check (notes §07.1.5).
     */
    const val MIN = 26
}
