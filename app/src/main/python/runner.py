"""CaliEdu 的 Python 执行入口。

把一段代码跑起来，把 stdout 和异常原样带回去。
不注入任何模块，也不做沙箱——手机上跑的就是用户自己粘进来的代码。
"""

import builtins
import io
import sys
import traceback


class _Capture(io.StringIO):
    """抓输出的缓冲区。用户代码 close() 它也不能真关——关了取结果就会 ValueError。"""

    def close(self):
        pass


def _no_input(*args, **kwargs):
    raise RuntimeError(
        "这个终端一次只执行一行，没有可交互的输入流，input() 用不了。"
        "把值直接写进代码，或者用变量传进来。"
    )


# 终端会话：跨命令保留变量和 import，关掉页面再打开也还在。
# 用独立的 builtins 副本，只给终端换掉 input()；试跑仍用原来的 builtins。
_session_builtins = dict(vars(builtins))
_session_builtins["input"] = _no_input
_session = {"__name__": "__main__", "__builtins__": _session_builtins}


def _execute(code, namespace, filename, mode="exec"):
    buf = _Capture()
    old_out, old_err, old_in = sys.stdout, sys.stderr, sys.stdin
    sys.stdout = buf
    sys.stderr = buf
    # 手机上 stdin 可能是关闭的；给它一个安全的空流，免得 input() 抛原始异常。
    sys.stdin = _Capture("")
    ok = True
    try:
        exec(compile(code, filename, mode), namespace)
    except SystemExit:
        pass
    except BaseException as exc:
        ok = False
        # 把本文件这一帧从 traceback 里摘掉，用户只该看到自己代码的错。
        tb = exc.__traceback__
        if tb is not None and tb.tb_frame.f_code.co_filename.endswith("runner.py"):
            tb = tb.tb_next
        exc.__traceback__ = tb
        text = "".join(traceback.format_exception(type(exc), exc, tb))
        if isinstance(exc, ValueError) and "closed file" in str(exc):
            text += "\n提示：终端的 stdout/stdin 不能关闭；input() 在这里也用不了。\n"
        buf.write(text)
    finally:
        sys.stdout, sys.stderr, sys.stdin = old_out, old_err, old_in
    return (ok, buf.getvalue())


def run(code):
    """试跑用：每次都是干净环境，跟终端会话互不干扰。"""
    return _execute(code, {"__name__": "__main__", "__builtins__": __builtins__}, "<caliedu>")


def repl(code):
    """终端用：沿用同一个 namespace，上一次定义的变量这次还在。"""
    stripped = code.strip()
    # single 模式和 python 交互解释器一样：表达式回显、赋值不回显。
    # 多行块（for / def 等）不能 single 编译，退回 exec。
    mode = "single" if stripped and "\n" not in stripped else "exec"
    return _execute(code, _session, "<terminal>", mode)


def clear():
    """终端「清屏」只清变量和输出，重新装上带安全 input() 的 builtins。"""
    _session.clear()
    _session.update({"__name__": "__main__", "__builtins__": _session_builtins})
    return (True, "")

