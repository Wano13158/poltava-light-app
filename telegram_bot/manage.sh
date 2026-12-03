#!/usr/bin/env bash
# Management script for Poltava Light Telegram Bot

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BOT_SCRIPT="$DIR/bot.py"
SERVICE_NAME="poltava-light-bot.service"

case "$1" in
    start)
        echo "Starting $SERVICE_NAME..."
        systemctl --user start "$SERVICE_NAME"
        systemctl --user status "$SERVICE_NAME" --no-pager
        ;;
    stop)
        echo "Stopping $SERVICE_NAME..."
        systemctl --user stop "$SERVICE_NAME"
        echo "Bot stopped."
        ;;
    restart)
        echo "Restarting $SERVICE_NAME..."
        systemctl --user restart "$SERVICE_NAME"
        systemctl --user status "$SERVICE_NAME" --no-pager
        ;;
    status)
        python3 "$BOT_SCRIPT" --status
        systemctl --user status "$SERVICE_NAME" --no-pager
        ;;
    broadcast)
        shift
        python3 "$BOT_SCRIPT" --broadcast "$@"
        ;;
    logs)
        journalctl --user -u "$SERVICE_NAME" -f
        ;;
    *)
        echo "Usage: $0 {start|stop|restart|status|broadcast|logs}"
        exit 1
        ;;
esac
