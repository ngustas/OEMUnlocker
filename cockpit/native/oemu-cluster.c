/* OEMUnlocker — (c) Realslow.7 — 7.wolslaeR
 *
 * oemu-cluster: shows the cockpit pictures on the cluster (FINDINGS 11, 12). An OpenKODE client window whose caption is
 * its displayable id; the display manager makes it a displayable with real buffers, and once the Java side switches
 * display 4 to a context holding that id, the cluster's H.264-over-MOST encoder sends what we draw.
 *
 *   oemu-cluster <did> <window w> <window h> <picture w> <picture h>
 *
 * stdin: pictures of picture w x h RGB565 pixels (little-endian, top row first), one after the other. Each one is
 * scaled into the window keeping its proportions (black bars) and shown at once. EOF ends the program.
 * stdout: "oemu-cluster: ready <w>x<h>" once the window can be shown, then only errors and the end line.
 * Same KD/EGL sequence as the stock loadandshowimage. Built by build.sh against stubs of the unit's own libraries. */
#include <stdio.h>
#include <stdlib.h>
#include <unistd.h>
#include <signal.h>
#include <EGL/egl.h>
#include <GLES2/gl2.h>
#include <KD/kd.h>

extern KDint kdInitializeNV(void);
extern void kdTerminateNV(void);

static const char *VS = "attribute vec2 p; attribute vec2 t; varying vec2 v;"
                        "void main() { gl_Position = vec4(p, 0.0, 1.0); v = t; }";
static const char *FS = "precision mediump float; uniform sampler2D s; varying vec2 v;"
                        "void main() { gl_FragColor = texture2D(s, v); }";

static int fail(const char *what) {
    printf("oemu-cluster: %s failed (egl 0x%x, kd %d)\n", what, eglGetError(), kdGetError());
    fflush(stdout);
    return 1;
}

static GLuint shader(GLenum type, const char *src) {
    GLuint s = glCreateShader(type);
    GLint ok = 0;
    glShaderSource(s, 1, &src, 0);
    glCompileShader(s);
    glGetShaderiv(s, GL_COMPILE_STATUS, &ok);
    return ok ? s : 0;
}

/* whole picture or nothing; 0 at EOF or on an error */
static int readAll(unsigned char *b, int n) {
    while (n > 0) {
        int r = read(0, b, n);
        if (r <= 0) return 0;
        b += r; n -= r;
    }
    return 1;
}

int main(int argc, char **argv) {
    static const EGLint cfgAttr[] = { EGL_SURFACE_TYPE, EGL_WINDOW_BIT, EGL_RENDERABLE_TYPE, EGL_OPENGL_ES2_BIT,
                                      EGL_RED_SIZE, 5, EGL_GREEN_SIZE, 6, EGL_BLUE_SIZE, 5, EGL_NONE };
    static const EGLint ctxAttr[] = { EGL_CONTEXT_CLIENT_VERSION, 2, EGL_NONE };
    EGLDisplay dpy; EGLConfig cfg; EGLint n; EGLSurface surf; EGLContext ctx;
    EGLNativeWindowType nw; KDWindow *win; KDint32 size[2];
    GLuint prog, vs, fs, tex;
    GLfloat q[16], sx, sy;
    unsigned char *pic;
    int w, h, pw, ph, bytes, frames = 0;

    if (argc != 6) { printf("usage: %s <did> <window w> <window h> <picture w> <picture h>\n", argv[0]); return 2; }
    w = atoi(argv[2]); h = atoi(argv[3]); pw = atoi(argv[4]); ph = atoi(argv[5]);
    if (w <= 0 || h <= 0 || pw <= 0 || ph <= 0) return 2;
    bytes = pw * ph * 2;
    pic = malloc(bytes);
    if (!pic) return fail("malloc");
    signal(SIGPIPE, SIG_IGN);

    kdInitializeNV();
    dpy = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    if (dpy == EGL_NO_DISPLAY || !eglInitialize(dpy, 0, 0)) return fail("eglInitialize");
    if (!eglChooseConfig(dpy, cfgAttr, &cfg, 1, &n) || n < 1) return fail("eglChooseConfig");
    win = kdCreateWindow(dpy, cfg, 0);
    if (!win) return fail("kdCreateWindow");
    if (kdSetWindowPropertycv(win, KD_WINDOWPROPERTY_CAPTION, argv[1])) return fail("caption");
    size[0] = w; size[1] = h;
    if (kdSetWindowPropertyiv(win, KD_WINDOWPROPERTY_SIZE, size)) return fail("size");
    if (kdRealizeWindow(win, &nw)) return fail("kdRealizeWindow");
    surf = eglCreateWindowSurface(dpy, cfg, nw, 0);
    if (surf == EGL_NO_SURFACE) return fail("eglCreateWindowSurface");
    ctx = eglCreateContext(dpy, cfg, EGL_NO_CONTEXT, ctxAttr);
    if (ctx == EGL_NO_CONTEXT || !eglMakeCurrent(dpy, surf, surf, ctx)) return fail("eglMakeCurrent");
    eglQuerySurface(dpy, surf, EGL_WIDTH, &n); w = n;
    eglQuerySurface(dpy, surf, EGL_HEIGHT, &n); h = n;

    vs = shader(GL_VERTEX_SHADER, VS);
    fs = shader(GL_FRAGMENT_SHADER, FS);
    if (!vs || !fs) return fail("shader");
    prog = glCreateProgram();
    glAttachShader(prog, vs);
    glAttachShader(prog, fs);
    glBindAttribLocation(prog, 0, "p");
    glBindAttribLocation(prog, 1, "t");
    glLinkProgram(prog);
    glGetProgramiv(prog, GL_LINK_STATUS, &n);
    if (!n) return fail("glLinkProgram");
    glUseProgram(prog);
    glUniform1i(glGetUniformLocation(prog, "s"), 0);

    glGenTextures(1, &tex);
    glBindTexture(GL_TEXTURE_2D, tex);
    glPixelStorei(GL_UNPACK_ALIGNMENT, 2);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGB, pw, ph, 0, GL_RGB, GL_UNSIGNED_SHORT_5_6_5, 0);

    /* the picture's proportions kept: the larger side fills the window; texture row 0 (top row) at the top */
    sx = (GLfloat) pw / w; sy = (GLfloat) ph / h;
    if (sx > sy) { sy /= sx; sx = 1; } else { sx /= sy; sy = 1; }
    q[0] = -sx; q[1] = -sy; q[2] = 0; q[3] = 1;
    q[4] = sx;  q[5] = -sy; q[6] = 1; q[7] = 1;
    q[8] = -sx; q[9] = sy;  q[10] = 0; q[11] = 0;
    q[12] = sx; q[13] = sy; q[14] = 1; q[15] = 0;
    glVertexAttribPointer(0, 2, GL_FLOAT, GL_FALSE, 16, q);
    glVertexAttribPointer(1, 2, GL_FLOAT, GL_FALSE, 16, q + 2);
    glEnableVertexAttribArray(0);
    glEnableVertexAttribArray(1);
    glViewport(0, 0, w, h);
    glClearColor(0, 0, 0, 1);
    glClear(GL_COLOR_BUFFER_BIT);
    eglSwapBuffers(dpy, surf);
    printf("oemu-cluster: ready %dx%d\n", w, h);
    fflush(stdout);

    while (readAll(pic, bytes)) {
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, pw, ph, GL_RGB, GL_UNSIGNED_SHORT_5_6_5, pic);
        glClear(GL_COLOR_BUFFER_BIT);
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
        eglSwapBuffers(dpy, surf);
        frames++;
    }

    printf("oemu-cluster: end, %d pictures\n", frames);
    fflush(stdout);
    eglMakeCurrent(dpy, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
    eglDestroyContext(dpy, ctx);
    eglDestroySurface(dpy, surf);
    kdDestroyWindow(win);
    eglTerminate(dpy);
    kdTerminateNV();
    return 0;
}
