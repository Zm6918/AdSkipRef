#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
scan_dex.py —— 扫一个目录下所有 classes*.dex，检查 AdSkipRef 需要的指纹在不在。

纯 Python（只用标准库），不依赖 androguard。用法：

    python3 tools/scan_dex.py /path/to/dex_dir
    python3 tools/scan_dex.py /path/to/dex_dir --dump com.tt.miniapphost.ad.AbsBdpAdDependService

输出分三块：
  1. 类是否定义（defined / referenced-but-missing / 完全没见过）
  2. 每个目标类的方法清单（名字 + 返回类型 + 参数个数）
  3. 关键方法名/字段名在整个 dex 集合里的出现次数（区分"定义"和"只是字符串"）

判定原则：
  - defined            ：class_defs 里有它，方法可直接列出来
  - referenced-missing ：字符串池里有 'Lxxx;'，但没有 class_def → 定义在别的 dex（漏传/插件）
  - not found          ：完全没有
"""
import glob
import os
import struct
import sys


# ---------------------------------------------------------------- dex 解析

def _uleb(b, off):
    r = 0
    s = 0
    while True:
        x = b[off]
        off += 1
        r |= (x & 0x7F) << s
        if not (x & 0x80):
            break
        s += 7
    return r, off


class Dex:
    def __init__(self, path):
        self.path = path
        self.name = os.path.basename(path)
        b = self.b = open(path, 'rb').read()
        if b[:4] != b'dex\n':
            raise ValueError('not a dex: ' + path)

        sn, soff = struct.unpack_from('<II', b, 0x38)
        self.strs = []
        for i in range(sn):
            so = struct.unpack_from('<I', b, soff + 4 * i)[0]
            _, p = _uleb(b, so)
            e = b.index(b'\x00', p)
            self.strs.append(b[p:e].decode('utf-8', 'ignore'))

        tn, toff = struct.unpack_from('<II', b, 0x40)
        self.types = [struct.unpack_from('<I', b, toff + 4 * i)[0] for i in range(tn)]

        pn, poff = struct.unpack_from('<II', b, 0x48)
        self.protos = [struct.unpack_from('<III', b, poff + 12 * i) for i in range(pn)]

        fn, foff = struct.unpack_from('<II', b, 0x50)
        self.fields = [struct.unpack_from('<HHI', b, foff + 8 * i) for i in range(fn)]

        mn, moff = struct.unpack_from('<II', b, 0x58)
        self.methods = [struct.unpack_from('<HHI', b, moff + 8 * i) for i in range(mn)]

        cn, coff = struct.unpack_from('<II', b, 0x60)
        self.class_defs = {}
        for i in range(cn):
            base = coff + 32 * i
            cidx, _acc, sup, _if, _src, _ann, cdo, _sv = struct.unpack_from('<IIIIIIII', b, base)
            if cidx < len(self.types):
                t = self.types[cidx]
                if t < len(self.strs):
                    self.class_defs[self.strs[t]] = (sup, cdo)

    # -- 协议/签名 --
    def ret_type(self, pid):
        return self.strs[self.types[self.protos[pid][1]]]

    def params(self, pid):
        poff = self.protos[pid][2]
        if poff == 0:
            return []
        n = struct.unpack_from('<I', self.b, poff)[0]
        return [self.strs[self.types[struct.unpack_from('<H', self.b, poff + 4 + 2 * i)[0]]]
                for i in range(n)]

    def class_methods(self, desc):
        """[(name, ret, params, access)]"""
        if desc not in self.class_defs:
            return []
        _sup, cdo = self.class_defs[desc]
        if cdo == 0:
            return []
        off = cdo
        sf, off = _uleb(self.b, off)
        inf, off = _uleb(self.b, off)
        dm, off = _uleb(self.b, off)
        vm, off = _uleb(self.b, off)
        for _ in range(sf + inf):                      # 跳过字段
            _, off = _uleb(self.b, off)
            _, off = _uleb(self.b, off)
        out = []
        for count in (dm, vm):
            idx = 0
            for _ in range(count):
                diff, off = _uleb(self.b, off)
                acc, off = _uleb(self.b, off)
                _code, off = _uleb(self.b, off)
                idx += diff
                if idx >= len(self.methods):
                    continue
                _c, pid, nidx = self.methods[idx]
                out.append((self.strs[nidx], self.ret_type(pid), self.params(pid), acc))
        return out


# ---------------------------------------------------------------- 目标清单

TARGETS = {
    'L1_standard': 'Lcom/tt/miniapphost/ad/AbsBdpAdDependService;',
    'L1_minigame': 'Lcom/minigame/merge/miniapphost/ad/AbsBdpAdDependService;',
    'T5_game_mgr': 'Lcom/minigame/merge/miniapp/ad/GameAdManagerService;',
    'T5_miniapp_mgr': 'Lcom/tt/miniapphost/ad/manager/impl/MiniAppAdManagerServiceImpl;',
    'T1_base_ad': 'Lcom/ss/android/excitingvideo/model/BaseAd;',
    'T3_reward_lynx': 'Lcom/bytedance/android/ad/reward/dynamicad/AbsRewardLynxFragment;',
    'T2_lynx_1': 'LX/1BzY;',
    'T2_lynx_2': 'LX/C1BzY;',
}

KEY_METHODS = ['isSupportAd', 'LJJLIIIIJ', 'LJIIZILJ', 'Os0', 'adParser']
KEY_FIELDS = ['adGsonObj', 'LIZIZ', 'effective_inspire_time']


def main():
    if len(sys.argv) < 2:
        print(__doc__)
        return 1
    d = sys.argv[1]
    dump_cls = None
    if '--dump' in sys.argv:
        dump_cls = sys.argv[sys.argv.index('--dump') + 1]

    files = sorted(glob.glob(os.path.join(d, 'classes*.dex')),
                   key=lambda s: int(''.join(c for c in os.path.basename(s) if c.isdigit()) or 0))
    if not files:
        print('没有找到 classes*.dex，检查路径：' + d)
        return 1

    print('共 %d 个 dex：%s\n' % (len(files), ', '.join(os.path.basename(f) for f in files)))
    missing_nums = []
    for n in range(1, 60):
        name = 'classes.dex' if n == 1 else 'classes%d.dex' % n
        if not os.path.exists(os.path.join(d, name)):
            missing_nums.append(n)
            if len(missing_nums) > 8:
                break
    if missing_nums:
        print('⚠️  编号不连续，缺：%s（抖音 26 卷应到 classes26.dex）\n'
              % ', '.join('classes%d.dex' % n for n in missing_nums))

    dexes = []
    for f in files:
        try:
            dexes.append(Dex(f))
        except Exception as e:
            print('! 解析失败 %s: %s' % (f, e))

    # 1. 类是否定义
    print('=' * 78)
    print('① 目标类定义情况')
    print('=' * 78)
    for tag, desc in TARGETS.items():
        found = [(dx.name) for dx in dexes if desc in dx.class_defs]
        if found:
            print('  %-16s %-58s DEFINED in %s' % (tag, desc, ','.join(found)))
        else:
            ref = [dx.name for dx in dexes if desc in dx.strs]
            if ref:
                print('  %-16s %-58s referenced-missing（引用在 %s，定义不在）'
                      % (tag, desc, ','.join(ref[:3])))
            else:
                print('  %-16s %-58s NOT FOUND' % (tag, desc))

    # 2. 方法清单
    print('\n' + '=' * 78)
    print('② 目标类的方法（只列有 class_def 的）')
    print('=' * 78)
    for tag, desc in TARGETS.items():
        for dx in dexes:
            if desc in dx.class_defs:
                ms = dx.class_methods(desc)
                print('\n  [%s] %s  (%d 个方法)' % (tag, desc, len(ms)))
                for name, ret, params, acc in ms[:40]:
                    print('      %-12s (%s) -> %s' % (name, ', '.join(p.strip('L;') for p in params), ret.strip('L;')))
                break

    if dump_cls:
        desc = 'L' + dump_cls.replace('.', '/') + ';'
        for dx in dexes:
            if desc in dx.class_defs:
                print('\n[--dump] %s in %s' % (desc, dx.name))
                for name, ret, params, acc in dx.class_methods(desc):
                    print('    %-14s (%s) -> %s' % (name, ', '.join(params), ret))
                break
        else:
            print('\n[--dump] %s 未在任何 dex 中定义' % desc)

    # 3. 关键名字统计
    print('\n' + '=' * 78)
    print('③ 关键方法名/字段名的出现次数（字符串池层面，只作参考）')
    print('=' * 78)
    allstr = set()
    for dx in dexes:
        allstr.update(dx.strs)
    for k in KEY_METHODS:
        n = sum(1 for s in allstr if s == k)
        print('  方法名 %-22s %s' % (k, '存在（混淆名，不唯一）' if n else '不存在'))
    for k in KEY_FIELDS:
        n = sum(1 for s in allstr if s == k)
        print('  字段名 %-22s %s' % (k, '存在' if n else '不存在'))

    print('\n提示：若某个目标类显示 referenced-missing，说明它定义在你没提供的 dex 里；')
    print('      补齐后重跑本脚本，② 里就能直接看到 41.6.0 的真实方法名和参数。')
    return 0


if __name__ == '__main__':
    sys.exit(main())
