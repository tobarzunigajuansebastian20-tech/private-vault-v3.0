package com.privatevault.app.core;

import java.math.*;
import java.util.*;

/**
 * Calculadora con precedencia (× ÷ antes que + −), decimales exactos y porcentaje
 * como en las calculadoras de bolsillo: 200 + 10% = 220; 200 × 10% = 20.
 * Teclas: 0-9 . + - * / % = C (todo) B (borrar) N (cambiar signo).
 */
public final class Calculator {
    private static final MathContext MC = new MathContext(16, RoundingMode.HALF_UP);
    private final StringBuilder expr = new StringBuilder();
    private boolean showingResult, error;
    private String lastOperation;

    public String expression() {
        return error ? "Error" : expr.length() == 0 ? "0" : expr.toString();
    }

    /** Operación completada por el último "=", o null. */
    public String lastOperation() {
        return lastOperation;
    }

    /** Resultado provisional mientras se escribe; vacío si no aplica. */
    public String preview() {
        if (error || showingResult || expr.length() == 0) return "";
        try {
            return format(evaluate(trimmed()));
        } catch (ArithmeticException | NumberFormatException e) {
            return "";
        }
    }

    public void press(char k) {
        lastOperation = null;
        if (error) {
            clear();
            if (k == 'C' || k == 'B') return;
        }
        if (k >= '0' && k <= '9') {
            if (showingResult) clear();
            String n = number();
            if (endsWith('%') || n.replaceAll("[-.]", "").length() >= 15) return;
            if (n.equals("0") || n.equals("-0")) expr.setLength(expr.length() - 1);
            expr.append(k);
        } else if (k == '.') {
            if (showingResult) clear();
            String n = number();
            if (endsWith('%') || n.contains(".")) return;
            expr.append(n.isEmpty() || n.equals("-") ? "0." : ".");
        } else if (k == '+' || k == '-' || k == '*' || k == '/') {
            showingResult = false;
            if (expr.length() == 0) expr.append('0');
            while (expr.length() > 0 && "+-*/.".indexOf(last()) >= 0) expr.setLength(expr.length() - 1);
            if (expr.length() == 0) expr.append('0');
            expr.append(k);
        } else if (k == '%') {
            showingResult = false;
            if (expr.length() > 0 && Character.isDigit(last())) expr.append('%');
        } else if (k == 'N') {
            showingResult = false;
            int start = numberStart();
            if (endsWith('%')) return;
            if (start < expr.length() && expr.charAt(start) == '-') expr.deleteCharAt(start);
            else expr.insert(start, '-');
        } else if (k == 'B') {
            if (showingResult) clear();
            else if (expr.length() > 0) expr.setLength(expr.length() - 1);
        } else if (k == 'C') {
            clear();
        } else if (k == '=') {
            if (expr.length() == 0 || showingResult) return;
            String input = trimmed();
            try {
                String result = format(evaluate(input));
                lastOperation = input + " = " + result;
                expr.setLength(0);
                expr.append(result);
                showingResult = true;
            } catch (ArithmeticException | NumberFormatException e) {
                error = true;
            }
        }
    }

    private void clear() {
        expr.setLength(0);
        showingResult = error = false;
    }

    private char last() {
        return expr.charAt(expr.length() - 1);
    }

    private boolean endsWith(char c) {
        return expr.length() > 0 && last() == c;
    }

    /** Un '-' es signo (no resta) al principio o justo después de un operador. */
    private int numberStart() {
        int i = expr.length();
        while (i > 0) {
            char c = expr.charAt(i - 1);
            if (Character.isDigit(c) || c == '.') i--;
            else if (c == '-' && (i == 1 || "+-*/".indexOf(expr.charAt(i - 2)) >= 0)) return i - 1;
            else break;
        }
        return i;
    }

    private String number() {
        return expr.substring(numberStart());
    }

    private String trimmed() {
        String s = expr.toString();
        while (!s.isEmpty() && "+-*/.".indexOf(s.charAt(s.length() - 1)) >= 0) s = s.substring(0, s.length() - 1);
        return s.isEmpty() ? "0" : s;
    }

    static BigDecimal evaluate(String s) {
        BigDecimal sum = BigDecimal.ZERO, term = null;
        char addOp = '+', mulOp = 0;
        int i = 0;
        while (i < s.length()) {
            int start = i;
            if (s.charAt(i) == '-') i++;
            while (i < s.length() && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.')) i++;
            // Un resultado puede venir en notación científica (1E+20).
            if (i < s.length() && s.charAt(i) == 'E') {
                i += 2;
                while (i < s.length() && Character.isDigit(s.charAt(i))) i++;
            }
            BigDecimal value = new BigDecimal(s.substring(start, i));
            boolean percent = i < s.length() && s.charAt(i) == '%';
            if (percent) {
                while (i < s.length() && s.charAt(i) == '%') {
                    value = value.divide(BigDecimal.valueOf(100), MC);
                    i++;
                }
                boolean alone = mulOp == 0 && (i >= s.length() || "+-".indexOf(s.charAt(i)) >= 0);
                if (alone && start > 0) value = sum.multiply(value, MC);
            }
            if (mulOp == '*') term = term.multiply(value, MC);
            else if (mulOp == '/') {
                if (value.signum() == 0) throw new ArithmeticException("división por cero");
                term = term.divide(value, MC);
            } else term = value;
            mulOp = 0;
            char op = i < s.length() ? s.charAt(i++) : 0;
            if (op == '*' || op == '/') mulOp = op;
            else {
                sum = addOp == '+' ? sum.add(term, MC) : sum.subtract(term, MC);
                addOp = op;
            }
        }
        return sum;
    }

    static String format(BigDecimal v) {
        if (v.signum() == 0) return "0";
        v = v.round(new MathContext(15, RoundingMode.HALF_UP)).stripTrailingZeros();
        int magnitude = v.precision() - v.scale();
        return magnitude > 15 || magnitude < -9 ? v.toString() : v.toPlainString();
    }
}
