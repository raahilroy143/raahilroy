package com.example.calculator;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

public class MainActivity extends Activity {
    private EditText display;
    private String currentInput = "";
    private String operator = "";
    private double operand1 = 0;
    private boolean newOperation = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        
        display = findViewById(R.id.display);
        
        setupButtons();
    }

    private void setupButtons() {
        int[] buttonIds = {
            R.id.btn0, R.id.btn1, R.id.btn2, R.id.btn3, R.id.btn4,
            R.id.btn5, R.id.btn6, R.id.btn7, R.id.btn8, R.id.btn9,
            R.id.btnAdd, R.id.btnSubtract, R.id.btnMultiply, R.id.btnDivide,
            R.id.btnEquals, R.id.btnClear, R.id.btnDot
        };
        
        View.OnClickListener listener = new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Button b = (Button) v;
                String text = b.getText().toString();
                
                if (text.equals("C")) {
                    clearAll();
                } else if (text.equals("=")) {
                    calculate();
                } else if (text.equals("+") || text.equals("-") || 
                          text.equals("×") || text.equals("÷")) {
                    setOperator(text);
                } else if (text.equals(".")) {
                    inputDecimal();
                } else {
                    inputDigit(text);
                }
            }
        };
        
        for (int id : buttonIds) {
            findViewById(id).setOnClickListener(listener);
        }
    }

    private void inputDigit(String digit) {
        if (newOperation) {
            currentInput = digit;
            newOperation = false;
        } else {
            if (currentInput.length() < 12) {
                currentInput += digit;
            }
        }
        display.setText(currentInput);
    }

    private void inputDecimal() {
        if (newOperation) {
            currentInput = "0.";
            newOperation = false;
        } else if (!currentInput.contains(".")) {
            currentInput += ".";
        }
        display.setText(currentInput);
    }

    private void setOperator(String op) {
        if (!operator.isEmpty() && !newOperation) {
            calculate();
        }
        operand1 = Double.parseDouble(currentInput);
        operator = op;
        newOperation = true;
    }

    private void calculate() {
        if (operator.isEmpty() || newOperation) return;
        
        double operand2 = Double.parseDouble(currentInput);
        double result = 0;
        
        switch (operator) {
            case "+":
                result = operand1 + operand2;
                break;
            case "-":
                result = operand1 - operand2;
                break;
            case "×":
                result = operand1 * operand2;
                break;
            case "÷":
                if (operand2 == 0) {
                    display.setText("Error");
                    clearAll();
                    return;
                }
                result = operand1 / operand2;
                break;
        }
        
        display.setText(formatResult(result));
        currentInput = String.valueOf(result);
        operator = "";
        newOperation = true;
    }

    private String formatResult(double result) {
        if (result == (long) result) {
            return String.valueOf((long) result);
        }
        return String.valueOf(result);
    }

    private void clearAll() {
        currentInput = "";
        operator = "";
        operand1 = 0;
        newOperation = true;
        display.setText("0");
    }
}