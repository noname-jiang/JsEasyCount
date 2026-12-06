/*
 * 姜易记账 · JsEasyCount
 * 开发者：Noname Jiang
 * 许可：MIT License
 */

package com.jseasycount.domain;

import com.jseasycount.R;
import com.jseasycount.util.L10n;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 账户类型：资产/负债、估值类、可记账类，规则对齐原 Flutter 版。 */
public final class AccountTypes {

    public static final String CASH = "cash";
    public static final String BANK_CARD = "bank_card";
    public static final String CREDIT_CARD = "credit_card";
    public static final String ALIPAY = "alipay";
    public static final String WECHAT = "wechat";
    public static final String OTHER = "other";
    public static final String REAL_ESTATE = "real_estate";
    public static final String VEHICLE = "vehicle";
    public static final String INVESTMENT = "investment";
    public static final String INSURANCE = "insurance";
    public static final String SOCIAL_FUND = "social_fund";
    public static final String LOAN = "loan";

    public static final List<String> ORDER = Arrays.asList(
            CASH, BANK_CARD, CREDIT_CARD, ALIPAY, WECHAT, OTHER,
            REAL_ESTATE, VEHICLE, INVESTMENT, INSURANCE, SOCIAL_FUND, LOAN);

    private static final Set<String> LIABILITY = new HashSet<>(Arrays.asList(CREDIT_CARD, LOAN));
    private static final Set<String> VALUATION = new HashSet<>(Arrays.asList(
            REAL_ESTATE, VEHICLE, INVESTMENT, INSURANCE, SOCIAL_FUND, LOAN));

    private AccountTypes() {
    }

    public static String label(String type) {
        if (CASH.equals(type)) {
            return L10n.s(R.string.acc_cash);
        }
        if (BANK_CARD.equals(type)) {
            return L10n.s(R.string.acc_bank_card);
        }
        if (CREDIT_CARD.equals(type)) {
            return L10n.s(R.string.acc_credit_card);
        }
        if (ALIPAY.equals(type)) {
            return L10n.s(R.string.acc_alipay);
        }
        if (WECHAT.equals(type)) {
            return L10n.s(R.string.acc_wechat);
        }
        if (REAL_ESTATE.equals(type)) {
            return L10n.s(R.string.acc_real_estate);
        }
        if (VEHICLE.equals(type)) {
            return L10n.s(R.string.acc_vehicle);
        }
        if (INVESTMENT.equals(type)) {
            return L10n.s(R.string.acc_investment);
        }
        if (INSURANCE.equals(type)) {
            return L10n.s(R.string.acc_insurance);
        }
        if (SOCIAL_FUND.equals(type)) {
            return L10n.s(R.string.acc_social_fund);
        }
        if (LOAN.equals(type)) {
            return L10n.s(R.string.acc_loan);
        }
        return L10n.s(R.string.acc_other);
    }

    public static boolean isLiability(String type) {
        return LIABILITY.contains(type);
    }

    public static boolean isValuationOnly(String type) {
        return VALUATION.contains(type);
    }

    public static boolean isTradable(String type) {
        return !isValuationOnly(type);
    }

    /** 估值账户余额恒等于初始估值 */
    public static boolean usesInitialBalance(String type) {
        return isValuationOnly(type);
    }
}
