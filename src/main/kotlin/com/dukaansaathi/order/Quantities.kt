package com.dukaansaathi.order

/** Same rules as the app: shops order whole petis and bundles, never single packets. */
const val PCS_PER_BUNDLE = 12
const val BUNDLES_PER_PETI = 12

fun pieces(peti: Int, bundle: Int) = (peti * BUNDLES_PER_PETI + bundle) * PCS_PER_BUNDLE
