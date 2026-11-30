package com.shadow.gamebyshadowamitendu;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.Nullable;

public class TicTacToeBoard extends View {

    private final int boardColour;
    private final int XColour;
    private final int OColour;
    private final int winningLineColour;
    private boolean winningLine = false;

    private final Paint paint = new Paint();

    private int cellSize;
    private final GameLogic game;
    private final HapticManager haptics;

    private int lastRow = -1;
    private int lastCol = -1;
    private float markerScale = 1.0f;
    private final Runnable cpuRunnable = this::cpuMove;

    public TicTacToeBoard(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);

        game = new GameLogic();
        haptics = new HapticManager(context);

        TypedArray a = context.getTheme().obtainStyledAttributes(attrs, R.styleable.TicTacToeBoard, 0, 0);

        try {
            boardColour = a.getInteger(R.styleable.TicTacToeBoard_boardColour, 0);
            XColour = a.getInteger(R.styleable.TicTacToeBoard_XColour, 0);
            OColour = a.getInteger(R.styleable.TicTacToeBoard_OColour, 0);
            winningLineColour = a.getInteger(R.styleable.TicTacToeBoard_winningLineColour, 0);
        } finally {
            a.recycle();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        int dimension = Math.min(getMeasuredWidth(), getMeasuredHeight());
        cellSize = dimension / 3;
        setMeasuredDimension(dimension, dimension);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setAntiAlias(true);

        drawGameBoard(canvas);
        drawMarkers(canvas);

        if (winningLine) {
            paint.setColor(winningLineColour);
            drawWinningLine(canvas);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();

        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            int row = (cellSize > 0) ? (int) (y / cellSize) : 0;
            int col = (cellSize > 0) ? (int) (x / cellSize) : 0;

            // Block board if game ended, CPU's turn, or peer's P2P turn
            if (game.isGameOver() || winningLine || (game.isSinglePlayer() && game.getPlayer() == game.getAiMarker()) || (!game.isMyTurn())) {
                return false;
            }

            if (cellSize > 0 && row >= 0 && row < 3 && col >= 0 && col < 3) {
                if (!winningLine && game.updateGameBoard(row + 1, col + 1)) {
                    haptics.tick();
                    animateMarker(row, col);
                    invalidate();

                    if (game.winnerCheck()) {
                        if (game.getWinType()[2] != -1) {
                            winningLine = true;
                        }
                        invalidate();
                    } else {
                        // If single player and it's now CPU's turn (player is already advanced in updateGameBoard)
                        if (game.isSinglePlayer() && game.getPlayer() == game.getAiMarker()) {
                            postDelayed(cpuRunnable, 600);
                        }
                    }
                }
            }

            return true;
        }

        return false;
    }

    private void animateMarker(int row, int col) {
        lastRow = row;
        lastCol = col;
        android.view.animation.AccelerateDecelerateInterpolator interpolator = new android.view.animation.AccelerateDecelerateInterpolator();
        android.animation.ValueAnimator animator = android.animation.ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(300);
        animator.setInterpolator(interpolator);
        animator.addUpdateListener(animation -> {
            markerScale = (float) animation.getAnimatedValue();
            invalidate();
        });
        animator.start();
    }

    private void cpuMove() {
        int[] move = game.getBestMove();
        if (move != null) {
            game.updateGameBoard(move[0] + 1, move[1] + 1);
            haptics.tick();
            animateMarker(move[0], move[1]);
            invalidate();

            if (game.winnerCheck()) {
                if (game.getWinType()[2] != -1) {
                    winningLine = true;
                }
                invalidate();
            }
        }
    }

    public void triggerCpuMoveIfNeeded() {
        if (game.isSinglePlayer() && !game.isGameOver() && game.getPlayer() == game.getAiMarker()) {
            removeCallbacks(cpuRunnable);
            postDelayed(cpuRunnable, 600);
        }
    }

    public boolean applyPeerMove(int row, int col) {
        if (winningLine || !game.updatePeerBoard(row, col)) {
            return false;
        }
        haptics.tick();
        animateMarker(row - 1, col - 1);
        if (game.winnerCheck()) {
            if (game.getWinType()[2] != -1) {
                winningLine = true;
            }
        }
        invalidate();
        return true;
    }

    public GameLogic getGame() {
        return game;
    }

    public boolean isWinningLine() {
        return winningLine;
    }

    private void drawGameBoard(Canvas canvas) {
        paint.setColor(boardColour);
        paint.setStrokeWidth(16);
        paint.setStrokeCap(Paint.Cap.ROUND);

        // Draw vertical lines
        for (int c = 1; c < 3; c++) {
            canvas.drawLine(cellSize * c, 0, cellSize * c, canvas.getHeight(), paint);
        }

        // Draw horizontal lines
        for (int r = 1; r < 3; r++) {
            canvas.drawLine(0, cellSize * r, canvas.getWidth(), cellSize * r, paint);
        }
    }

    private void drawMarkers(Canvas canvas) {
        paint.setStrokeWidth(16);
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                if (game.getGameBoard()[r][c] != 0) {
                    float scale = (r == lastRow && c == lastCol) ? markerScale : 1.0f;
                    if (game.getGameBoard()[r][c] == 1) {
                        drawX(canvas, r, c, scale);
                    } else {
                        drawO(canvas, r, c, scale);
                    }
                }
            }
        }
    }

    private void drawX(Canvas canvas, int row, int col, float scale) {
        paint.setColor(XColour);

        float centerX = col * cellSize + cellSize / 2f;
        float centerY = row * cellSize + cellSize / 2f;
        float size = cellSize * 0.25f * scale;

        canvas.drawLine(centerX - size, centerY - size, centerX + size, centerY + size, paint);
        canvas.drawLine(centerX - size, centerY + size, centerX + size, centerY - size, paint);
    }

    private void drawO(Canvas canvas, int row, int col, float scale) {
        paint.setColor(OColour);

        float centerX = col * cellSize + cellSize / 2f;
        float centerY = row * cellSize + cellSize / 2f;
        float size = cellSize * 0.25f * scale;

        canvas.drawOval(centerX - size, centerY - size, centerX + size, centerY + size, paint);
    }

    private void drawWinningLine(Canvas canvas) {
        int row = game.getWinType()[0];
        int col = game.getWinType()[1];
        int lineType = game.getWinType()[2];

        paint.setStrokeWidth(16);
        paint.setColor(winningLineColour);
        paint.setStrokeCap(Paint.Cap.ROUND);

        switch (lineType) {
            case 1: // Horizontal
                canvas.drawLine(0, row * cellSize + cellSize / 2f, canvas.getWidth(), row * cellSize + cellSize / 2f, paint);
                break;
            case 2: // Vertical
                canvas.drawLine(col * cellSize + cellSize / 2f, 0, col * cellSize + cellSize / 2f, canvas.getHeight(), paint);
                break;
            case 3: // Diagonal top-left to bottom-right
                canvas.drawLine(0, 0, canvas.getWidth(), canvas.getHeight(), paint);
                break;
            case 4: // Diagonal bottom-left to top-right
                canvas.drawLine(0, canvas.getHeight(), canvas.getWidth(), 0, paint);
                break;
        }
    }

    public void setUpGame(Button playAgain, Button home, TextView playerDisplay, String[] name) {
        game.setPlayAgainBTN(playAgain);
        game.setHomeBTN(home);
        game.setPlayerTurn(playerDisplay);
        game.setPlayerNames(name);
    }

    public void resetGame() {
        removeCallbacks(cpuRunnable);
        game.resetGame();
        winningLine = false;
        lastRow = -1;
        lastCol = -1;
        markerScale = 1.0f;
        invalidate(); // Redraw the board
    }

    public void setReadOnlyBoard(int[][] board, int[] winType) {
        if (board != null) {
            int[][] gb = game.getGameBoard();
            for (int r = 0; r < 3; r++) {
                for (int c = 0; c < 3; c++) {
                    gb[r][c] = board[r][c];
                }
            }
        }
        if (winType != null && winType.length >= 3 && winType[2] != -1) {
            int[] wt = game.getWinType();
            wt[0] = winType[0];
            wt[1] = winType[1];
            wt[2] = winType[2];
            winningLine = true;
        } else {
            winningLine = false;
        }
        setOnTouchListener((v, event) -> true);
        invalidate();
    }
}
