package com.wego.controller.web;

/**
 * What the error page says (templates/error/error.html): what happened, in the app's own
 * words, and the one thing to do next. The page never shows an exception's message, an
 * error code or the server's time: those go to the log.
 *
 * @param status the HTTP status, shown small at the foot of the page
 * @param title what happened: 「找不到這一頁」
 * @param text why it may have happened and what helps
 * @param retryHref the address to try again, when trying again can help; else null
 * @param signIn true when the next step is to sign in rather than to go to the trips
 */
public record ErrorPage(int status, String title, String text, String retryHref, boolean signIn) {

    /**
     * The page for a status.
     *
     * @contract
     *   - post: title and text are never null or empty
     *   - post: retryHref != null only for a server-side failure (5xx) of a GET request
     *           whose path is a path on this site (starts with one "/", no "\")
     *   - post: signIn only for 401
     *   - calledBy: ErrorController, WebExceptionHandler
     *
     * @param status the HTTP status
     * @param method the method of the request that failed, may be null
     * @param path the path of the request that failed, without its query, may be null
     * @return the page
     */
    public static ErrorPage of(int status, String method, String path) {
        String retry = status >= 500 && "GET".equalsIgnoreCase(method) && isOwnPath(path) ? path : null;
        return switch (status) {
            case 400 -> new ErrorPage(status, "這個網址打不開",
                    "網址的格式不對，可能是連結沒有複製完整。", null, false);
            case 401 -> new ErrorPage(status, "要先登入",
                    "登入之後就能看這一頁。", null, true);
            case 403 -> new ErrorPage(status, "你沒有這一頁的權限",
                    "可能你不是這個行程的成員，或是你的角色不能做這件事。可以請行程的擁有者邀你加入或調整角色。",
                    null, false);
            case 404 -> new ErrorPage(status, "找不到這一頁",
                    "它可能已經被刪掉了，或是連結不完整。", null, false);
            case 405 -> new ErrorPage(status, "這個網址不能直接開啟",
                    "這個動作要從畫面上的按鈕進行。", null, false);
            case 502, 503, 504 -> new ErrorPage(status, "現在連不上",
                    "服務暫時沒有回應，通常幾分鐘內會恢復。", retry, false);
            default -> status >= 500
                    ? new ErrorPage(status, "我們這邊出了問題",
                            "不是你的操作造成的，你的資料沒有變動。等一下再試一次。", retry, false)
                    : new ErrorPage(status, "這一頁打不開",
                            "回到行程，再從那裡進來一次。", null, false);
        };
    }

    /**
     * The page for an action the app's own rules refused, when no controller showed the
     * reason in place.
     *
     * @contract
     *   - post: status 400, nothing to try again, the next step is the trips
     *   - calledBy: WebExceptionHandler
     */
    public static ErrorPage refused() {
        return new ErrorPage(400, "這個動作沒有完成",
                "現在的狀態不能這樣做，內容沒有變動。回到行程，看過最新的內容之後再試。", null, false);
    }

    private static boolean isOwnPath(String path) {
        return path != null && path.startsWith("/") && !path.startsWith("//") && path.indexOf('\\') < 0;
    }
}
