package com.dukaansaathi.order

/** Same rules as the app: shops order whole petis and bundles, never single packets. */
const val PCS_PER_BUNDLE = 12
const val BUNDLES_PER_PETI = 12
const val GST_PERCENT = 18

fun bundles(peti: Int, bundle: Int) = peti * BUNDLES_PER_PETI + bundle

/** GST on a whole-rupee subtotal, rounded half up. */
fun gstOn(subtotal: Int) = (subtotal * GST_PERCENT + 50) / 100
