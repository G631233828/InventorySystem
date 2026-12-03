/**
 * 钉钉数据表单拉取（客户管理 / 项目名称 / 供应商 通用）
 * 调用 /dingTalkSync/forms、/dingTalkSync/preview、/dingTalkSync/apply
 */
(function (window, $) {
    'use strict';

    var BASE = (function () {
        var scripts = document.getElementsByTagName('script');
        for (var i = 0; i < scripts.length; i++) {
            var src = scripts[i].src || '';
            if (src.indexOf('dingtalkSync.js') >= 0) {
                var p = src.replace(/^https?:\/\/[^/]+/, '');
                var idx = p.indexOf('/js/admin/dingtalkSync.js');
                if (idx >= 0) return p.substring(0, idx + 1);
            }
        }
        return '/';
    })();

    var currentModule = '', moduleName = '', previewRows = [], modalReady = false;

    function esc(v) {
        return String(v == null ? '' : v)
            .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
            .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
    }

    function showMsg(text, isErr) {
        var $m = $('#dingSyncMsg');
        $m.attr('class', 'alert ' + (isErr ? 'alert-danger' : 'alert-info')).html(esc(text)).show();
    }

    function loading(on) {
        $('#dingSyncLoading').toggle(!!on);
        $('#dingPreviewBtn, #dingApplyBtn, #dingBackBtn').prop('disabled', !!on);
    }

    function buildModal() {
        if (modalReady) return;
        var html = ''
            + '<div class="modal fade" id="dingSyncModal" tabindex="-1" role="dialog" aria-hidden="true">'
            + '  <div class="modal-dialog modal-lg" role="document" style="width:92%;max-width:1200px;">'
            + '    <div class="modal-content">'
            + '      <div class="modal-header">'
            + '        <button type="button" class="close" data-dismiss="modal" aria-label="Close"><span aria-hidden="true">&times;</span></button>'
            + '        <h4 class="modal-title" id="dingSyncTitle">从钉钉拉取数据</h4>'
            + '      </div>'
            + '      <div class="modal-body">'
            + '        <div id="dingStep1">'
            + '          <div class="form-group">'
            + '            <label for="dingFormSelect">选择钉钉数据表单</label>'
            + '            <select id="dingFormSelect" class="form-control"></select>'
            + '            <p class="help-block" id="dingFormTip"></p>'
            + '          </div>'
            + '          <button type="button" class="btn btn-primary" id="dingPreviewBtn">开始拉取</button>'
            + '        </div>'
            + '        <div id="dingStep2" style="display:none;">'
            + '          <div id="dingStats" class="alert alert-info"></div>'
            + '          <div id="dingDiffWrap" style="max-height:460px;overflow:auto;"></div>'
            + '          <hr/>'
            + '          <button type="button" class="btn btn-default" id="dingBackBtn">重新选择表单</button> '
            + '          <button type="button" class="btn btn-success" id="dingApplyBtn">确认导入选中项</button>'
            + '        </div>'
            + '        <div id="dingSyncLoading" style="display:none;margin-top:10px;">正在处理，请稍候…</div>'
            + '        <div id="dingSyncMsg" class="alert" style="display:none;margin-top:10px;"></div>'
            + '      </div>'
            + '    </div>'
            + '  </div>'
            + '</div>';
        $('body').append(html);
        modalReady = true;

        $('#dingFormSelect').on('change', function () {
            var $opt = $(this).find('option:selected');
            if ($opt.length && $opt.attr('data-allowed') === 'false') {
                showMsg('警告：该表单不属于「' + moduleName + '」模块，拉取时会被服务端拒绝，请选择标记为本模块可用的表单。', true);
            } else {
                $('#dingSyncMsg').hide();
            }
        });

        $('#dingPreviewBtn').on('click', function () {
            var formCode = $('#dingFormSelect').val();
            if (!formCode) { showMsg('请先选择钉钉表单', true); return; }
            $('#dingStep2').hide();
            $('#dingSyncMsg').hide();
            loading(true);
            $.ajax({
                url: BASE + 'dingTalkSync/preview',
                type: 'POST',
                data: { module: currentModule, formCode: formCode },
                dataType: 'json',
                success: function (res) {
                    loading(false);
                    if (!res.ok) { showMsg(res.msg, true); return; }
                    renderPreview(res);
                },
                error: function (xhr) {
                    loading(false);
                    showMsg('拉取失败：' + (xhr.responseText || xhr.status), true);
                }
            });
        });

        $('#dingBackBtn').on('click', function () {
            $('#dingStep2').hide();
            $('#dingStep1').show();
            $('#dingSyncMsg').hide();
        });

        $('#dingApplyBtn').on('click', function () {
            var arr = [];
            $('.ding-row-check:checked').each(function () {
                var i = $(this).attr('data-i');
                var row = previewRows[i];
                var o = { id: row.id || '', selected: true };
                $('.ding-field[data-i="' + i + '"]').each(function () {
                    o[$(this).attr('data-key')] = $(this).val();
                });
                arr.push(o);
            });
            if (!arr.length) { showMsg('请先勾选要导入的数据', true); return; }
            if (!window.confirm('确认导入选中的 ' + arr.length + ' 条数据？')) return;
            loading(true);
            $.ajax({
                url: BASE + 'dingTalkSync/apply',
                type: 'POST',
                contentType: 'application/json;charset=UTF-8',
                data: JSON.stringify(arr),
                dataType: 'json',
                success: function (res) {
                    loading(false);
                    if (!res.ok) { showMsg(res.msg, true); return; }
                    window.alert(res.msg);
                    location.reload();
                },
                error: function (xhr) {
                    loading(false);
                    showMsg('导入失败：' + (xhr.responseText || xhr.status), true);
                }
            });
        });
    }

    function renderPreview(res) {
        previewRows = res.rows || [];
        $('#dingStats').html('钉钉表单：<b>' + esc(res.formName) + '</b>　完全一致已忽略：<b>' + res.same
            + '</b> 条　需确认：<b>' + res.total + '</b> 条（可修改表格内容后再勾选导入）');

        if (!previewRows.length) {
            $('#dingDiffWrap').html('<div class="alert alert-success">没有需要确认的数据，全部与本地一致。</div>');
            $('#dingStep1').hide();
            $('#dingStep2').show();
            return;
        }

        var fields = previewRows[0].fields || [];
        var html = '<table class="table table-bordered table-striped" style="font-size:12px;margin-bottom:0;">'
            + '<thead><tr><th style="width:46px;">选择</th><th style="width:60px;">类型</th>';
        for (var k = 0; k < fields.length; k++) {
            html += '<th style="min-width:130px;">' + esc(fields[k].label) + '</th>';
        }
        html += '<th style="min-width:150px;">本地当前值</th><th style="min-width:160px;">说明</th></tr></thead><tbody>';
        for (var i = 0; i < previewRows.length; i++) {
            var row = previewRows[i];
            var conflict = row.action === '冲突';
            html += '<tr' + (conflict ? ' class="danger"' : '') + '>'
                + '<td><input type="checkbox" class="ding-row-check" data-i="' + i + '" checked></td>'
                + '<td>' + esc(row.action) + '</td>';
            var locals = [];
            for (var j = 0; j < row.fields.length; j++) {
                var f = row.fields[j];
                if (f.local) locals.push(esc(f.label) + '：' + esc(f.local));
                html += '<td><input type="text" class="form-control input-sm ding-field" data-i="' + i
                    + '" data-key="' + esc(f.key) + '" value="' + esc(f.remote) + '" title="钉钉值（可修改）"></td>';
            }
            html += '<td>' + (locals.join('<br/>') || '—') + '</td>'
                + '<td>' + esc(row.note) + (row.title ? '<br/><span class="text-muted">' + esc(row.title) + '</span>' : '') + '</td>'
                + '</tr>';
        }
        html += '</tbody></table>';
        $('#dingDiffWrap').html(html);
        $('#dingStep1').hide();
        $('#dingStep2').show();
    }

    window.openDingTalkSync = function (module) {
        currentModule = module;
        buildModal();
        $('#dingSyncModal').modal({ backdrop: 'static', keyboard: false });
        $('#dingStep2').hide();
        $('#dingStep1').show();
        $('#dingSyncMsg').hide();
        $('#dingFormSelect').html('<option value="">加载中…</option>');
        $('#dingFormTip').text('');
        $.ajax({
            url: BASE + 'dingTalkSync/forms',
            type: 'GET',
            data: { module: module },
            dataType: 'json',
            success: function (res) {
                if (!res.ok) { showMsg(res.msg, true); $('#dingFormSelect').html(''); return; }
                moduleName = res.moduleName;
                $('#dingSyncTitle').text('从钉钉拉取数据 - ' + moduleName);
                var html = '<option value="">请选择数据表单</option>';
                var arr = res.forms || [];
                for (var i = 0; i < arr.length; i++) {
                    var f = arr[i];
                    var tag = f.allowed ? '【本模块可用】' : '【非本模块】';
                    html += '<option value="' + esc(f.formCode) + '" data-allowed="' + (f.allowed ? 'true' : 'false') + '">'
                        + tag + ' ' + esc(f.name) + '</option>';
                }
                $('#dingFormSelect').html(html);
                $('#dingFormTip').text('当前模块：' + moduleName + '，只接受「' + res.keyword
                    + '」相关表单；共加载 ' + arr.length + ' 个钉钉表单，可用表单已排在最前。');
            },
            error: function (xhr) {
                showMsg('加载表单列表失败：' + (xhr.responseText || xhr.status), true);
                $('#dingFormSelect').html('');
            }
        });
    };

})(window, jQuery);
