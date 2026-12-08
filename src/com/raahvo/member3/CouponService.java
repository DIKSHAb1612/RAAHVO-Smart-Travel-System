package com.raahvo.member3;

import com.raahvo.common.InMemoryDatabase;
import com.raahvo.exception.CustomException;

import java.util.ArrayList;
import java.util.List;

/**
 * ============================================================================
 * RAAHVO - Smart Travel Booking & Trip Planning System
 * Module: Member 3 - Trip Planning & Packages
 * ============================================================================
 * Class: CouponService
 * Course Concepts:
 * - Collections (HashMap for fast O(1) coupon code lookup)
 * - Custom Exceptions (INVALID_COUPON, COUPON_EXPIRED, MIN_AMOUNT_NOT_MET)
 */
public class CouponService {
    private final InMemoryDatabase inMemoryDb;

    public CouponService() {
        this.inMemoryDb = InMemoryDatabase.getInstance();
    }

    /**
     * Retrieves all valid, active coupons available for customers
     */
    public List<Coupon> getAvailableCoupons() {
        List<Coupon> activeCoupons = new ArrayList<>();
        for (Coupon c : inMemoryDb.coupons.values()) {
            if (c.isActive()) {
                activeCoupons.add(c);
            }
        }
        return activeCoupons;
    }

    /**
     * Validates a coupon code and computes the final discount.
     * Throws granular domain exceptions explaining exact rejection reason.
     */
    public double validateAndCalculateDiscount(String code, double bookingTotal) throws CustomException {
        if (code == null || code.trim().isEmpty()) {
            return 0.0;
        }
        String cleanCode = code.trim().toUpperCase();
        
        // Course Concept: HashMap O(1) lookup
        Coupon coupon = inMemoryDb.coupons.get(cleanCode);

        if (coupon == null) {
            throw new CustomException("INVALID_COUPON", "Coupon code '" + cleanCode + "' does not exist.");
        }
        if (!coupon.isActive()) {
            throw new CustomException("COUPON_EXPIRED", "Coupon code '" + cleanCode + "' has expired or is inactive.");
        }
        if (bookingTotal < coupon.getMinBookingAmount()) {
            throw new CustomException("MIN_AMOUNT_NOT_MET", "Coupon '" + cleanCode + "' requires a minimum booking of ₹"
                    + coupon.getMinBookingAmount() + " (Current: ₹" + bookingTotal + ").");
        }

        return coupon.calculateDiscount(bookingTotal);
    }
}
