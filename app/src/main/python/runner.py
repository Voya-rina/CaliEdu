"""CaliEdu 的 Python 执行入口。

把一段代码跑起来，把 stdout 和异常原样带回去。
不注入任何模块，也不做沙箱——手机上跑的就是用户自己粘进来的代码。
"""

import io
import sys
import traceback

# 终端会话：跨命令保留变量和 import，关掉页面再打开也还在。
_session = {"__name__": "__main__", "__builtins__": __builtins__}


def _execute(code, namespace, filename, mode="exec"):
    buf = io.StringIO()
    old_out, old_err = sys.stdout, sys.stderr
    sys.stdout = buf
    sys.stderr = buf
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
        buf.write("".join(traceback.format_exception(type(exc), exc, tb)))
    finally:
        sys.stdout, sys.stderr = old_out, old_err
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
    """终端「清屏」只清输出，变量留着——Python 的 %reset 才清变量。"""
    _session.clear()
    _session.update({"__name__": "__main__", "__builtins__": __builtins__})
    return (True, "")

