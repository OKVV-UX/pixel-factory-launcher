// Tiny no-libc helper: pin selected threads to the fastest CPU cluster.
// Built for aarch64 Android with raw syscalls so it has no Bionic dependency.

static inline long sc3(long n, long a, long b, long c){
    register long x8 asm("x8") = n;
    register long x0 asm("x0") = a;
    register long x1 asm("x1") = b;
    register long x2 asm("x2") = c;
    asm volatile("svc #0" : "+r"(x0) : "r"(x8), "r"(x1), "r"(x2) : "memory");
    return x0;
}

static int read_file(const char* path, char* buf, int n){
    long fd = sc3(56, -100, (long)path, 0); // openat(AT_FDCWD, path, O_RDONLY)
    if(fd < 0) return -1;
    long r = sc3(63, fd, (long)buf, n - 1); // read
    sc3(57, fd, 0, 0); // close
    if(r < 0) return -1;
    buf[r] = 0;
    return (int)r;
}

static int parse_u64(const char* s, unsigned long* out){
    unsigned long v = 0;
    int any = 0;
    while(*s == ' ' || *s == '\t' || *s == '\n') s++;
    while(*s >= '0' && *s <= '9'){
        v = v * 10 + (unsigned long)(*s - '0');
        any = 1;
        s++;
    }
    if(!any) return 0;
    if(*s != 0 && *s != '\n' && *s != ' ' && *s != '\t' && *s != '\r') return 0;
    *out = v;
    return 1;
}

static char* append_str(char* p, const char* s){
    while(*s) *p++ = *s++;
    return p;
}

static char* append_num(char* p, int n){
    char tmp[12];
    int i = 0;
    if(n == 0){ *p++ = '0'; return p; }
    while(n > 0){ tmp[i++] = (char)('0' + (n % 10)); n /= 10; }
    while(i > 0) *p++ = tmp[--i];
    return p;
}

static void build_path(char* dst, int cpu, const char* suffix){
    char* p = dst;
    p = append_str(p, "/sys/devices/system/cpu/cpu");
    p = append_num(p, cpu);
    p = append_str(p, suffix);
    *p = 0;
}

static unsigned char g_mask[128];
static int g_ready = 0;
static int g_count = 0;

static void ensure_mask(void){
    if(g_ready) return;
    g_ready = 1;
    unsigned long freq[64] = {0};
    int have[64] = {0};
    int n = 0;
    unsigned long maxf = 0;
    char path[160];
    char buf[64];
    for(int i = 0; i < 64; i++){
        build_path(path, i, "/cpufreq/cpuinfo_max_freq");
        if(read_file(path, buf, sizeof(buf)) > 0){
            unsigned long f;
            if(parse_u64(buf, &f) && f > 0){
                freq[i] = f;
                have[i] = 1;
                if(f > maxf) maxf = f;
                n++;
            }
        }
    }
    if(n > 0){
        unsigned long threshold = maxf - maxf / 10;
        for(int i = 0; i < 64; i++){
            if(have[i] && freq[i] >= threshold){
                g_mask[i / 8] |= (unsigned char)(1u << (i % 8));
                g_count++;
            }
        }
        return;
    }
    // Fallback: highest two present CPU directories.
    int maxcpu = -1;
    for(int i = 0; i < 64; i++){
        build_path(path, i, "");
        long fd = sc3(56, -100, (long)path, 0);
        if(fd >= 0){ sc3(57, fd, 0, 0); maxcpu = i; }
    }
    if(maxcpu >= 0){
        int a = maxcpu >= 1 ? maxcpu - 1 : maxcpu;
        g_mask[a / 8] |= (unsigned char)(1u << (a % 8));
        g_mask[maxcpu / 8] |= (unsigned char)(1u << (maxcpu % 8));
        g_count = (a == maxcpu) ? 1 : 2;
    }
}

int carrier_pin_tid(int tid){
    ensure_mask();
    if(g_count <= 0) return -1;
    return (int)sc3(122, tid, 128, (long)g_mask); // sched_setaffinity
}

int carrier_pin_self(void){
    return carrier_pin_tid(0);
}

int carrier_big_core_count(void){
    ensure_mask();
    return g_count;
}

__attribute__((visibility("default")))
int Java_com_dsh_mindustrylauncher_CarrierActivity_nativePinTid(void* env, void* cls, int tid){
    (void)env; (void)cls;
    return carrier_pin_tid(tid);
}

__attribute__((visibility("default")))
int Java_com_dsh_mindustrylauncher_CarrierActivity_nativeBigCoreCount(void* env, void* cls){
    (void)env; (void)cls;
    return carrier_big_core_count();
}
